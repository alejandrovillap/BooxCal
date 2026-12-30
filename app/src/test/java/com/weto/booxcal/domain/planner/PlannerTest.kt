package com.weto.booxcal.domain.planner

import com.weto.booxcal.data.local.dao.EventWithCalendar
import com.weto.booxcal.data.local.dao.TaskWithList
import com.weto.booxcal.data.local.entity.EventEntity
import com.weto.booxcal.data.local.entity.TaskEntity
import com.weto.booxcal.util.toDayMillis
import com.weto.booxcal.util.toMillis
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.LocalDate
import java.time.ZoneId

class PlannerTest {

    private val monday = LocalDate.of(2026, 12, 28)
    private val today = LocalDate.of(2026, 12, 30)

    private val zone = ZoneId.of("America/Mexico_City")

    private fun row(id: Long, title: String, due: LocalDate? = today, done: Boolean = false, notes: String? = null) =
        TaskWithList(
            task = TaskEntity(
                id = id, taskListId = 1, title = title, notes = notes, dueDayMillis = due?.toDayMillis(),
                completedAt = if (done) 1L else null, updatedAt = 0,
            ),
            listName = "Mis tareas",
            listColorArgb = 0,
        )

    private fun List<TaskWithList>.ids() = map { it.task.id }

    @Test
    fun `toda prioridad y marca vuelve igual tras guardarse en el titulo`() {
        for (letter in listOf(null) + PlannerTag.LETTERS) for (number in listOf(null, 1, 9)) for (mark in PlannerMark.entries) {
            if (letter == null && number != null) continue
            val tag = PlannerTag(letter, number, mark)
            val title = PlannerCodec.compose(tag, "Llamar al banco")
            assertEquals(title, PlannerTitle(tag, "Llamar al banco"), PlannerCodec.parse(title))
        }
        assertEquals("A1 · Llamar", PlannerCodec.compose(PlannerTag('A', 1), "Llamar"))
    }

    @Test
    fun `un titulo vacio conserva su prioridad`() {
        val title = PlannerCodec.compose(PlannerTag('A', 1), "")
        assertEquals(PlannerTitle(PlannerTag('A', 1), ""), PlannerCodec.parse(title))
    }

    @Test
    fun `se puede escribir a mano desde Google`() {
        assertEquals(PlannerTitle(PlannerTag('A', 1), "Llamar"), PlannerCodec.parse("a1 - Llamar"))
        assertEquals(PlannerTitle(PlannerTag('B', 2), "Informe"), PlannerCodec.parse("B2: Informe"))
    }

    @Test
    fun `los titulos normales no se tocan`() {
        for (title in listOf("Beber 2 litros", "Mi A1 del día", "A comer", "C: disco", "B2 inglés", "A1", "· punto", "")) {
            assertEquals(PlannerTitle(PlannerTag.EMPTY, title), PlannerCodec.parse(title))
            assertEquals(title, PlannerCodec.compose(PlannerTag.EMPTY, title))
        }
    }

    @Test
    fun `el dia se ordena A1, A2, B1 y lo demas al final`() {
        val rows = listOf(row(1, "sin"), row(2, "B1 · b"), row(3, "A2 → a"), row(4, "A1 · a"), row(5, "A · a"))
        assertEquals(listOf(4L, 3L, 5L, 2L, 1L), rows.sortedWith(pendingOrder).ids())
    }

    @Test
    fun `el siguiente numero libre mira solo lo pendiente del mismo dia`() {
        val rows = listOf(
            row(1, "A1 · x"), row(2, "A3 · x"), row(3, "A2 · x", due = today.plusDays(1)), row(4, "A2 · x", done = true),
        )
        assertEquals(2, nextFreeNumber('A', rows, today.toDayMillis(), null))
        assertEquals(1, nextFreeNumber('A', rows, today.toDayMillis(), 1))
        assertEquals(1, nextFreeNumber('B', rows, today.toDayMillis(), null))
    }

    @Test
    fun `cada tarea cae en su cuadrante`() {
        val matrix = buildMatrix(
            listOf(
                row(1, "A1 · hoy"), row(2, "B1 · vencida", due = today.minusDays(3)),
                row(3, "A1 · mañana", due = today.plusDays(1)), row(4, "B · sin fecha", due = null),
                row(5, "C1 · hoy"), row(6, "C1 · luego", due = today.plusDays(9)),
                row(7, "sin prioridad"), row(8, "A2 × cancelada", done = true),
            ),
            today,
        )
        assertEquals(listOf(2L, 1L), matrix.doNow.ids())
        assertEquals(listOf(3L, 4L), matrix.plan.ids())
        assertEquals(listOf(5L), matrix.delegate.ids())
        assertEquals(listOf(6L), matrix.drop.ids())
        assertEquals(listOf(7L), matrix.unsorted.ids())
    }

    @Test
    fun `rol y piedra van en las ultimas lineas y no alteran las notas`() {
        for (link in listOf(PlannerLink("Padre"), PlannerLink("Padre", "Cena con Mateo: 8 pm"))) {
            for (body in listOf("", "línea 1\nlínea 2", "Piedra caliza")) {
                assertEquals(link to body, LinkCodec.parse(LinkCodec.compose(link, body)))
            }
        }
        assertEquals("nota\n\nPiedra: Cena\nRol: Padre", LinkCodec.compose(PlannerLink("Padre", "Cena"), "nota"))
        assertNull(LinkCodec.compose(PlannerLink.EMPTY, "  "))
    }

    @Test
    fun `sin rol al final las notas quedan intactas`() {
        for (notes in listOf("Rol: x\notra cosa", "Piedra: caliza", "Rol:", "a<br>b", "  con espacios \n")) {
            assertEquals(PlannerLink.EMPTY to notes, LinkCodec.parse(notes))
        }
        assertEquals(PlannerLink.EMPTY to "", LinkCodec.parse(null))
    }

    @Test
    fun `se leen los saltos de linea de la web de Calendar`() {
        assertEquals(
            PlannerLink("Padre", "Cena") to "Reservar<br>mesa",
            LinkCodec.parse("Reservar<br>mesa<br><br>Piedra: Cena<br/>Rol: Padre<br>"),
        )
    }

    private fun event(id: Long, day: LocalDate, notes: String?, hour: Int = 10, allDay: Boolean = false) = EventWithCalendar(
        event = EventEntity(
            id = id, calendarId = 1, title = "evento $id", description = notes, allDay = allDay, updatedAt = 0,
            startMillis = if (allDay) day.toDayMillis() else day.atTime(hour, 0).toMillis(zone),
            endMillis = if (allDay) day.plusDays(1).toDayMillis() else day.atTime(hour + 1, 0).toMillis(zone),
        ),
        calendarName = "c", calendarColorArgb = 0, calendarWritable = true,
    )

    @Test
    fun `de cada piedra cuelgan sus pasos y sus ratos de la agenda`() {
        val compass = buildCompass(
            listOf(
                row(1, "A1 · Propuesta", notes = "Rol: Líder"),
                row(2, "Índice", notes = "Piedra: propuesta\nRol: líder"),
                row(3, "Portada", due = null, notes = "Piedra: Propuesta\nRol: Líder"),
                row(4, "Suelto", notes = "Piedra: Otra\nRol: Líder"),
                row(5, "Otra semana", due = monday.plusDays(8), notes = "Piedra: Propuesta\nRol: Líder"),
                row(6, "Otro rol", notes = "Piedra: Propuesta\nRol: Padre"),
            ),
            roles = listOf("Líder"), weekStart = monday, today = today, zone = zone,
            events = listOf(
                event(1, today, "Piedra: Propuesta\nRol: Líder", hour = 12), event(2, monday, "Piedra: Propuesta\nRol: Líder"),
                event(3, today, "Rol: Líder"), event(4, today, "sin rol"),
                event(5, monday.minusDays(1), "Rol: Líder"), event(6, monday.plusDays(7), "Rol: Líder", allDay = true),
                event(7, monday.plusDays(6), "Rol: Vecino", hour = 22), event(8, monday, "Rol: Líder", allDay = true),
            ),
        )
        assertEquals(listOf("Líder", "Padre", "Vecino"), compass.roles.map { it.role })
        val leader = compass.roles[0]
        assertEquals(listOf(1L), leader.rocks.map { it.row.task.id })
        assertEquals(listOf(2L, 3L), leader.rocks[0].steps.ids())
        assertEquals(listOf(2L, 1L), leader.rocks[0].slots.map { it.event.id })
        assertEquals(listOf(4L), leader.tasks.ids())
        assertEquals(setOf(8L, 3L), leader.events.map { it.event.id }.toSet())
        assertEquals(listOf(6L), compass.roles[1].tasks.ids())
        assertEquals(listOf(7L), compass.roles[2].events.map { it.event.id })
        // Un paso nunca es una piedra por colocar.
        assertEquals(emptyList<Long>(), compass.waiting.ids())
    }

    @Test
    fun `se ofrecen las piedras pendientes del rol en la semana del dia elegido`() {
        val context = PlannerContext(
            roles = listOf("Padre"), purposes = mapOf("Padre" to "Estar presente"),
            tasks = listOf(
                row(1, "A2 · Cena", notes = "Rol: Padre"), row(2, "A1 · Cine", notes = "Rol: padre"),
                row(3, "Hecha", done = true, notes = "Rol: Padre"), row(4, "Paso", notes = "Piedra: Cena\nRol: Padre"),
                row(5, "Luego", due = monday.plusDays(7), notes = "Rol: Padre"), row(6, "Otro", notes = "Rol: Líder"),
            ),
        )
        assertEquals(listOf("Cine", "Cena"), context.rocksFor(PlannerLink("Padre"), null, today))
        assertEquals(listOf("Cine"), context.rocksFor(PlannerLink("Padre"), today, today, exceptId = 1))
        assertEquals(listOf("Luego", "Borrada"), context.rocksFor(PlannerLink("Padre", "Borrada"), monday.plusDays(9), today))
        assertEquals("Estar presente", context.purposeOf("padre"))
        assertEquals(listOf("Padre"), context.rolesWith("padre"))
        assertNull(context.purposeOf("Líder"))
    }

    @Test
    fun `la brujula reparte las piedras por rol y semana`() {
        val compass = buildCompass(
            listOf(
                row(1, "hecha", done = true, notes = "Rol: Padre"), row(2, "A1 · x", notes = "nota\n\nRol: padre"),
                row(3, "otra semana", due = monday.plusDays(7), notes = "Rol: Padre"),
                row(4, "atrasada", due = monday.minusDays(1), notes = "Rol: Padre"),
                row(5, "sin día", due = null, notes = "Rol: Líder"), row(6, "sin rol"),
                row(7, "domingo", due = monday.plusDays(6), notes = "Rol: Vecino"),
            ),
            roles = listOf("Padre", "Líder"), weekStart = monday, today = today,
        )
        assertEquals(listOf("Padre", "Líder", "Vecino"), compass.roles.map { it.role })
        assertEquals(listOf(listOf(2L, 1L), emptyList(), listOf(7L)), compass.roles.map { role -> role.rocks.map { it.row.task.id } })
        assertEquals(listOf(4L, 5L), compass.waiting.ids())
    }

    @Test
    fun `las otras semanas no arrastran lo pendiente`() {
        val rows = listOf(row(1, "atrasada", due = monday.minusDays(1), notes = "Rol: Padre"))
        assertEquals(emptyList<Long>(), buildCompass(rows, emptyList(), monday.plusDays(7), today).waiting.ids())
    }
}
