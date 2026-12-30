package com.weto.booxcal.domain.usecase

import com.weto.booxcal.data.local.dao.EventWithCalendar
import com.weto.booxcal.data.local.dao.TaskWithList
import com.weto.booxcal.domain.planner.pendingOrder
import com.weto.booxcal.util.toDayMillis
import java.time.LocalDate

/** Lo pendiente en la portada, visto desde el día elegido en el mes. */
data class ReminderGroups(
    val overdue: List<TaskWithList> = emptyList(),
    val day: List<TaskWithList> = emptyList(),
    val upcoming: List<TaskWithList> = emptyList(),
    val undated: List<TaskWithList> = emptyList(),
)

/**
 * Cada tarea sale una sola vez. [shownAbove] son las piedras de la semana, que
 * ya tienen su tarjeta y aquí sobrarían.
 */
fun buildReminderGroups(
    tasks: List<TaskWithList>,
    selected: LocalDate,
    today: LocalDate,
    shownAbove: Set<Long> = emptySet(),
): ReminderGroups {
    val pending = tasks
        .filter { it.task.completedAt == null && it.task.id !in shownAbove }
        .sortedWith(pendingOrder)
    val (day, others) = pending.partition { it.task.dueDayMillis == selected.toDayMillis() }
    val (undated, dated) = others.partition { it.task.dueDayMillis == null }
    val (overdue, upcoming) = dated.partition { it.task.dueDayMillis!! < today.toDayMillis() }
    return ReminderGroups(overdue, day, upcoming, undated)
}

/**
 * Los eventos con hora que ya acabaron, si hay los suficientes para que
 * plegarlos en una fila ahorre sitio.
 */
fun foldablePast(events: List<EventWithCalendar>, nowMillis: Long): List<EventWithCalendar> =
    events.filter { !it.event.allDay && it.event.endMillis <= nowMillis }.takeIf { it.size > 1 }.orEmpty()
