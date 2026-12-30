package com.weto.booxcal.ui.planner

import com.weto.booxcal.domain.planner.PlannerLink
import com.weto.booxcal.domain.planner.LinkCodec
import java.time.ZoneId
import kotlinx.coroutines.flow.Flow
import com.weto.booxcal.data.settings.PlannerMission
import com.weto.booxcal.data.repository.EventRepository
import com.weto.booxcal.data.local.dao.EventWithCalendar
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.weto.booxcal.data.local.dao.TaskWithList
import com.weto.booxcal.data.local.entity.TaskEntity
import com.weto.booxcal.data.repository.TaskRepository
import com.weto.booxcal.data.settings.AppSettings
import com.weto.booxcal.data.settings.SettingsStore
import com.weto.booxcal.data.sync.SyncScheduler
import com.weto.booxcal.di.Graph
import com.weto.booxcal.domain.planner.PlannerTag
import com.weto.booxcal.util.toDayMillis
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.time.DayOfWeek
import java.time.LocalDate

data class PlannerUiState(
    val tasks: List<TaskWithList> = emptyList(),
    val roles: List<String> = emptyList(),
    val mission: PlannerMission = PlannerMission(),
    val weekStart: DayOfWeek = AppSettings().weekStart,
    val hasList: Boolean = true,
    val loaded: Boolean = false,
)

/** Lo que comparten la ventana de prioridad, la matriz y la brújula. */
class PlannerViewModel(
    private val taskRepository: TaskRepository = Graph.taskRepository,
    private val eventRepository: EventRepository = Graph.eventRepository,
    private val settingsStore: SettingsStore = Graph.settings,
    private val syncScheduler: SyncScheduler = Graph.syncScheduler,
) : ViewModel() {

    val uiState: StateFlow<PlannerUiState> = combine(
        taskRepository.observeVisible(),
        settingsStore.settings,
    ) { tasks, settings ->
        PlannerUiState(
            tasks = tasks,
            roles = settings.plannerRoles,
            mission = settings.mission,
            weekStart = settings.weekStart,
            hasList = taskRepository.defaultTaskListId(settings.defaultTaskListId) != null,
            loaded = true,
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), PlannerUiState())

    /** [moveTo]: el día al que se pasa, o null para dejarla donde está. */
    fun apply(taskId: Long, tag: PlannerTag, moveTo: LocalDate?) = change {
        taskRepository.setPlanner(taskId, tag, moveTo)
    }

    fun toggle(taskId: Long, completed: Boolean) = change { taskRepository.setCompleted(taskId, completed) }

    fun weekEvents(week: LocalDate): Flow<List<EventWithCalendar>> =
        eventRepository.observeRange(week, week.plusDays(7), ZoneId.systemDefault())

    fun setMission(mission: PlannerMission) {
        viewModelScope.launch { settingsStore.setMission(mission) }
    }

    /** Una piedra grande o, si [link] ya nombra una, uno de sus pasos. */
    fun addTask(title: String, link: PlannerLink, due: LocalDate) = change {
        val listId = taskRepository.defaultTaskListId(settingsStore.settings.first().defaultTaskListId) ?: return@change
        taskRepository.create(
            TaskEntity(
                taskListId = listId,
                title = title.trim(),
                notes = LinkCodec.compose(link, ""),
                dueDayMillis = due.toDayMillis(),
                updatedAt = 0,
            )
        )
    }

    fun setRoles(roles: List<String>) {
        viewModelScope.launch { settingsStore.setPlannerRoles(roles) }
    }

    private fun change(block: suspend () -> Unit) {
        viewModelScope.launch {
            block()
            syncScheduler.syncSoon()
        }
    }
}
