package com.weto.booxcal.data.repository

import com.weto.booxcal.data.local.AppDatabase
import com.weto.booxcal.data.local.dao.TaskWithList
import com.weto.booxcal.data.local.entity.SyncEntityType
import com.weto.booxcal.data.local.entity.TaskEntity
import com.weto.booxcal.data.settings.AppSettings
import com.weto.booxcal.domain.planner.LinkCodec
import com.weto.booxcal.domain.planner.PlannerCodec
import com.weto.booxcal.domain.planner.PlannerLink
import com.weto.booxcal.domain.planner.PlannerMark
import com.weto.booxcal.domain.planner.PlannerTag
import com.weto.booxcal.domain.planner.link
import com.weto.booxcal.domain.planner.startsIn
import com.weto.booxcal.domain.planner.weekMillis
import com.weto.booxcal.util.MILLIS_PER_DAY
import com.weto.booxcal.util.toDayMillis
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import java.time.LocalDate
import java.time.ZoneId

class TaskRepository(
    private val db: AppDatabase,
    private val now: () -> Long = System::currentTimeMillis,
) {
    private val taskDao = db.taskDao()
    private val taskListDao = db.taskListDao()
    private val syncMapDao = db.syncMapDao()

    fun observeVisible(): Flow<List<TaskWithList>> = taskDao.observeVisible()

    fun observeDueInRange(from: LocalDate, toExclusive: LocalDate): Flow<List<TaskWithList>> =
        taskDao.observeDueInRange(
            from.toEpochDay() * MILLIS_PER_DAY,
            toExclusive.toEpochDay() * MILLIS_PER_DAY,
        )

    fun observeById(id: Long): Flow<TaskWithList?> = taskDao.observeById(id)

    suspend fun getById(id: Long): TaskEntity? = taskDao.getById(id)

    suspend fun defaultTaskListId(preferred: Long): Long? {
        if (preferred != 0L && taskListDao.getById(preferred) != null) return preferred
        return taskListDao.getDefault()?.id
    }

    suspend fun create(task: TaskEntity): Long {
        val sortIndex = taskDao.nextTopSortIndex(task.taskListId)
        return taskDao.insert(
            task.copy(
                id = 0,
                sortIndex = sortIndex,
                dirty = true,
                deleted = false,
                purged = false,
                updatedAt = now(),
            )
        )
    }

    suspend fun update(task: TaskEntity) {
        taskDao.update(task.copy(dirty = true, updatedAt = now()))
    }

    suspend fun setCompleted(id: Long, completed: Boolean) {
        val task = taskDao.getById(id) ?: return
        val planner = PlannerCodec.parse(task.title)
        // Reabrir una cancelada es dejar de tenerla cancelada.
        val uncancel = !completed && planner.tag.mark == PlannerMark.CANCELLED
        taskDao.update(
            task.copy(
                title = if (uncancel) {
                    PlannerCodec.compose(planner.tag.copy(mark = PlannerMark.NONE), planner.text)
                } else {
                    task.title
                },
                completedAt = if (completed) now() else null,
                // Al reabrir una tarea purgada hay que devolverla a la vista.
                purged = false,
                dirty = true,
                updatedAt = now(),
            )
        )
    }

    /**
     * Pone prioridad y marca, y pasa la tarea a otro día si [moveTo] lo dice.
     * Cancelada cuenta como terminada: Google no tiene otra forma de quitarla
     * de lo pendiente sin borrarla.
     */
    suspend fun setPlanner(id: Long, tag: PlannerTag, moveTo: LocalDate?) {
        val task = taskDao.getById(id) ?: return
        val current = PlannerCodec.parse(task.title)
        val wasCancelled = current.tag.mark == PlannerMark.CANCELLED
        update(
            task.copy(
                title = PlannerCodec.compose(tag, current.text),
                dueDayMillis = moveTo?.toDayMillis() ?: task.dueDayMillis,
                completedAt = when {
                    tag.mark == PlannerMark.CANCELLED -> task.completedAt ?: now()
                    wasCancelled || moveTo != null -> null
                    else -> task.completedAt
                },
                purged = false,
            )
        )
    }

    /** Pasa la tarea al día en que se le apartó hora, si sigue pendiente. */
    suspend fun setDue(id: Long, due: LocalDate) {
        val task = taskDao.getById(id) ?: return
        if (task.completedAt != null || task.dueDayMillis == due.toDayMillis()) return
        update(task.copy(dueDayMillis = due.toDayMillis()))
    }

    /**
     * La piedra [from] se llama ahora [to]: sus pasos y sus ratos de la agenda
     * la siguen por el nombre, así que en esa semana se les cambia también.
     */
    suspend fun relinkRock(from: PlannerLink, to: PlannerLink, week: LocalDate, zone: ZoneId = ZoneId.systemDefault()) {
        val days = week.weekMillis()
        taskDao.observeVisible().first()
            .filter { row -> row.link.serves(from) && row.task.dueDayMillis.let { it == null || it in days } }
            .forEach { row ->
                update(row.task.copy(notes = LinkCodec.compose(to, LinkCodec.parse(row.task.notes).second)))
            }
        db.eventDao().search(from.rock.orEmpty())
            .filter { it.calendarWritable && it.link.serves(from) && it.startsIn(days, zone) }
            .forEach { row ->
                val body = LinkCodec.parse(row.event.description).second
                db.eventDao().update(
                    row.event.copy(description = LinkCodec.compose(to, body), dirty = true, updatedAt = now())
                )
            }
    }

    suspend fun reorder(orderedIds: List<Long>) {
        orderedIds.forEachIndexed { index, id -> taskDao.setSortIndex(id, index * 100L) }
    }

    suspend fun delete(id: Long) {
        val task = taskDao.getById(id) ?: return
        val backendId = taskListDao.getById(task.taskListId)?.backendId.orEmpty()
        val mapped = syncMapDao.forLocal(SyncEntityType.TASK, id, backendId)
        if (mapped == null) {
            taskDao.deleteRow(id)
            syncMapDao.deleteAllForLocal(SyncEntityType.TASK, id)
        } else {
            taskDao.markDeleted(id, now())
        }
    }

    /**
     * Aplica la política de retención (§9). Se llama en cada sincronización y
     * al arrancar la app; es idempotente.
     *
     * Si la retención pasa a "nunca purgar", lo ya purgado vuelve: la purga es
     * una vista, no una destrucción.
     */
    /**
     * Recalcula la purga desde cero. Se llama al cambiar la retención en
     * ajustes: subir el plazo tiene que devolver a la vista lo que se ocultó
     * con el plazo anterior.
     */
    suspend fun recomputeRetention(settings: AppSettings): Int {
        taskDao.unpurgeAll()
        return applyRetention(settings)
    }

    suspend fun applyRetention(settings: AppSettings): Int {
        if (!settings.purgeEnabled) return -taskDao.unpurgeAll()
        val retentionMillis = settings.retentionDays.toLong() * MILLIS_PER_DAY
        return taskDao.purgeExpired(retentionMillis, now())
    }
}
