package com.weto.booxcal.domain.usecase

import com.weto.booxcal.data.local.dao.EventWithCalendar
import com.weto.booxcal.data.local.dao.TaskWithList
import com.weto.booxcal.data.local.entity.EventEntity
import com.weto.booxcal.data.local.entity.TaskEntity
import com.weto.booxcal.util.toDayMillis
import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.LocalDate

class HomeRemindersTest {

    private val today = LocalDate.of(2026, 12, 30)

    private fun row(id: Long, title: String, due: LocalDate?, done: Boolean = false) = TaskWithList(
        task = TaskEntity(
            id = id, taskListId = 1, title = title, dueDayMillis = due?.toDayMillis(),
            completedAt = if (done) 1L else null, updatedAt = 0,
        ),
        listName = "Mis tareas",
        listColorArgb = 0,
    )

    private fun List<TaskWithList>.ids() = map { it.task.id }

    private val tasks = listOf(
        row(1, "B1 · Portugués", today), row(2, "A1 · Entrenamiento", today), row(3, "Hecha", today, done = true),
        row(4, "Atrasada", today.minusDays(2)), row(5, "Maestría", today.plusDays(4)), row(6, "Otro día", today.plusDays(1)),
        row(7, "Sin fecha", null),
    )

    @Test
    fun `cada tarea sale una vez y las piedras de la semana ninguna`() {
        val groups = buildReminderGroups(tasks, today, today, shownAbove = setOf(5L))
        assertEquals(listOf(4L), groups.overdue.ids())
        assertEquals(listOf(2L, 1L), groups.day.ids())
        assertEquals(listOf(6L), groups.upcoming.ids())
        assertEquals(listOf(7L), groups.undated.ids())
    }

    @Test
    fun `al elegir otro dia lo suyo va en su grupo y lo de hoy no se pierde`() {
        val tomorrow = buildReminderGroups(tasks, today.plusDays(1), today)
        assertEquals(listOf(6L), tomorrow.day.ids())
        assertEquals(listOf(4L), tomorrow.overdue.ids())
        assertEquals(listOf(2L, 1L, 5L), tomorrow.upcoming.ids())

        val past = buildReminderGroups(tasks, today.minusDays(2), today)
        assertEquals(listOf(4L), past.day.ids())
        assertEquals(emptyList<Long>(), past.overdue.ids())
    }

    @Test
    fun `solo se pliega lo que ya acabo y si son varios`() {
        fun event(id: Long, start: Long, end: Long, allDay: Boolean = false) = EventWithCalendar(
            event = EventEntity(id = id, calendarId = 1, title = "E$id", startMillis = start, endMillis = end, allDay = allDay, updatedAt = 0),
            calendarColorArgb = 0, calendarName = "Trabajo", calendarWritable = true,
        )
        val day = listOf(event(1, 0, 100, allDay = true), event(2, 0, 10), event(3, 10, 20), event(4, 15, 40))
        assertEquals(listOf(2L, 3L), foldablePast(day, 20).map { it.event.id })
        assertEquals(emptyList<Long>(), foldablePast(day, 15).map { it.event.id })
    }
}
