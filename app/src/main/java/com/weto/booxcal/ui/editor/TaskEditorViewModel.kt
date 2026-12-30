package com.weto.booxcal.ui.editor

import com.weto.booxcal.util.startOfWeek
import com.weto.booxcal.ui.planner.plannerContext
import com.weto.booxcal.domain.planner.PlannerLink
import com.weto.booxcal.domain.planner.PlannerContext
import com.weto.booxcal.domain.planner.LinkCodec
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.weto.booxcal.data.local.AppDatabase
import com.weto.booxcal.data.local.entity.TaskEntity
import com.weto.booxcal.data.local.entity.TaskListEntity
import com.weto.booxcal.data.repository.InkNoteRepository
import com.weto.booxcal.data.repository.TaskRepository
import com.weto.booxcal.data.settings.SettingsStore
import com.weto.booxcal.data.sync.SyncScheduler
import com.weto.booxcal.di.Graph
import com.weto.booxcal.domain.planner.PlannerCodec
import com.weto.booxcal.domain.planner.PlannerMark
import com.weto.booxcal.domain.planner.PlannerTag
import com.weto.booxcal.domain.planner.nextFreeNumber
import com.weto.booxcal.ink.InkDocument
import com.weto.booxcal.util.MILLIS_PER_DAY
import com.weto.booxcal.util.toDayMillis
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import java.time.LocalDate
import com.weto.booxcal.R

data class TaskForm(
    val id: Long? = null,
    val title: String = "",
    val notes: String = "",
    val dueDate: LocalDate? = null,
    val completed: Boolean = false,
    /** Prioridad y marca; [title] va sin ellas. */
    val tag: PlannerTag = PlannerTag.EMPTY,
    /** Rol y piedra de la brújula semanal; [notes] va sin sus líneas. */
    val link: PlannerLink = PlannerLink.EMPTY,
    val planner: PlannerContext = PlannerContext(),
    val taskListId: Long = 0,
    val inkNoteId: Long? = null,
    val inkDocument: InkDocument = InkDocument.EMPTY,
    val lists: List<TaskListEntity> = emptyList(),
    val strokeWidth: Float = 3f,
    val ocrLanguageTag: String = "es",
    val loading: Boolean = true,
    val saved: Boolean = false,
    val deleted: Boolean = false,
    val error: String? = null,
) {
    val isNew: Boolean get() = id == null
    val canSave: Boolean get() = taskListId != 0L && !loading

    /** Cancelada y pendiente a la vez no existe: cada cambio arrastra al otro. */
    fun withCompleted(done: Boolean): TaskForm = copy(
        completed = done,
        tag = if (!done && tag.mark == PlannerMark.CANCELLED) tag.copy(mark = PlannerMark.NONE) else tag,
    )

    fun withTag(value: PlannerTag): TaskForm = copy(
        tag = value,
        completed = when {
            value.mark == PlannerMark.CANCELLED -> true
            tag.mark == PlannerMark.CANCELLED -> false
            else -> completed
        },
    )

    fun nextNumber(letter: Char): Int = nextFreeNumber(letter, planner.tasks, dueDate?.toDayMillis(), exceptId = id)
}

class TaskEditorViewModel(
    private val taskId: Long?,
    private val initialDueDate: LocalDate?,
    private val taskRepository: TaskRepository = Graph.taskRepository,
    private val inkNoteRepository: InkNoteRepository = Graph.inkNoteRepository,
    private val settingsStore: SettingsStore = Graph.settings,
    private val syncScheduler: SyncScheduler = Graph.syncScheduler,
    private val database: AppDatabase = Graph.database,
) : ViewModel() {

    private val _form = MutableStateFlow(TaskForm())
    val form: StateFlow<TaskForm> = _form.asStateFlow()

    private var loadedEntity: TaskEntity? = null

    init {
        viewModelScope.launch { load() }
    }

    private suspend fun load() {
        val settings = settingsStore.settings.first()
        val lists = database.taskListDao().getAll()
        val existing = taskId?.let { taskRepository.getById(it) }
        loadedEntity = existing
        val context = settings.plannerContext(taskRepository.observeVisible().first())

        _form.value = if (existing == null) {
            TaskForm(
                planner = context,
                dueDate = initialDueDate,
                taskListId = taskRepository.defaultTaskListId(settings.defaultTaskListId) ?: 0L,
                lists = lists,
                strokeWidth = settings.inkStrokeWidth,
                ocrLanguageTag = settings.ocrLanguageTag,
                loading = false,
            )
        } else {
            val ink = existing.inkNoteId?.let { inkNoteRepository.load(it)?.second }
            val planner = PlannerCodec.parse(existing.title)
            val (link, notes) = LinkCodec.parse(existing.notes)
            TaskForm(
                id = existing.id,
                title = planner.text,
                tag = planner.tag,
                notes = notes,
                link = link,
                planner = context,
                dueDate = existing.dueDayMillis?.let {
                    LocalDate.ofEpochDay(Math.floorDiv(it, MILLIS_PER_DAY))
                },
                completed = existing.completedAt != null,
                taskListId = existing.taskListId,
                inkNoteId = existing.inkNoteId,
                inkDocument = ink ?: InkDocument.EMPTY,
                lists = lists,
                strokeWidth = settings.inkStrokeWidth,
                ocrLanguageTag = settings.ocrLanguageTag,
                loading = false,
            )
        }
    }

    fun update(transform: (TaskForm) -> TaskForm) {
        _form.value = transform(_form.value)
    }

    fun save(document: InkDocument) {
        val form = _form.value
        if (!form.canSave) return

        viewModelScope.launch {
            runCatching {
                val inkNoteId = persistInk(form, document)
                val base = loadedEntity ?: TaskEntity(
                    taskListId = form.taskListId,
                    title = "",
                    updatedAt = 0,
                )
                val entity = base.copy(
                    id = form.id ?: 0,
                    taskListId = form.taskListId,
                    title = PlannerCodec.compose(form.tag, form.title.trim()),
                    notes = LinkCodec.compose(form.link, form.notes),
                    dueDayMillis = form.dueDate?.toDayMillis(),
                    completedAt = when {
                        !form.completed -> null
                        base.completedAt != null -> base.completedAt
                        else -> System.currentTimeMillis()
                    },
                    // Reabrir o reeditar una tarea purgada la devuelve a la vista.
                    purged = false,
                    inkNoteId = inkNoteId,
                    deleted = false,
                )
                if (form.isNew) taskRepository.create(entity) else taskRepository.update(entity)
                loadedEntity?.let { relinkSteps(it, form) }
                syncScheduler.syncNow()
            }.onSuccess {
                _form.value = _form.value.copy(saved = true)
            }.onFailure { t ->
                _form.value = _form.value.copy(error = t.message ?: Graph.appContext.getString(R.string.editor_save_failed))
            }
        }
    }

    /** Si una piedra cambia de nombre o de rol, lo que cuelga de ella la sigue. */
    private suspend fun relinkSteps(before: TaskEntity, form: TaskForm) {
        val old = LinkCodec.parse(before.notes).first
        if (old.role == null || old.rock != null || form.link.role == null || form.link.rock != null) return
        val from = old.copy(rock = PlannerCodec.parse(before.title).text)
        val to = form.link.copy(rock = form.title)
        if (from.rock.isNullOrBlank() || to.rock.isNullOrBlank() || to.serves(from)) return
        val day = before.dueDayMillis?.let { LocalDate.ofEpochDay(Math.floorDiv(it, MILLIS_PER_DAY)) } ?: LocalDate.now()
        taskRepository.relinkRock(from, to, day.startOfWeek(form.planner.weekStart))
    }

    fun delete() {
        val id = _form.value.id ?: return
        viewModelScope.launch {
            taskRepository.delete(id)
            syncScheduler.syncNow()
            _form.value = _form.value.copy(deleted = true)
        }
    }

    private suspend fun persistInk(form: TaskForm, document: InkDocument): Long? {
        if (document.isEmpty) {
            form.inkNoteId?.let { inkNoteRepository.delete(it) }
            return null
        }
        return inkNoteRepository.save(
            id = form.inkNoteId,
            document = document,
            recognizedText = null,
            anchorDayMillis = null,
        )
    }
}
