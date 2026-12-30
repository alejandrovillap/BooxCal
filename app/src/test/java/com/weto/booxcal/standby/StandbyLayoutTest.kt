package com.weto.booxcal.standby

import com.weto.booxcal.standby.StandbyContent.Day
import com.weto.booxcal.standby.StandbyContent.Event
import com.weto.booxcal.standby.StandbyContent.Rock
import com.weto.booxcal.standby.StandbyContent.Rocks
import com.weto.booxcal.standby.StandbyContent.Task
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.time.DayOfWeek
import java.time.LocalDate

class StandbyLayoutTest {

    /** Dibuja en SVG con anchos aproximados y apunta dónde cae cada texto. */
    private class SvgCanvas(override val width: Float, override val height: Float) : StandbyCanvas {
        data class Placed(val text: String, val left: Float, val right: Float, val top: Float, val baseline: Float)

        val placed = mutableListOf<Placed>()
        private val out = StringBuilder()

        override fun measure(text: String, size: Float, font: StandbyFont): Float =
            text.sumOf { c -> if (c in "il.,:;·|'  ") 0.3 else if (c.isUpperCase() || c in "mw—…") 0.72 else 0.56 }.toFloat() * size

        override fun text(text: String, x: Float, baseline: Float, size: Float, font: StandbyFont, gray: Int) {
            placed += Placed(text, x, x + measure(text, size, font), baseline - size * 0.75f, baseline)
            val safe = text.replace("&", "&amp;").replace("<", "&lt;")
            out.append("<text x='$x' y='$baseline' font-size='$size' font-weight='${when (font) { StandbyFont.LIGHT -> 300; StandbyFont.NORMAL -> 400; StandbyFont.BOLD -> 700 }}' fill='rgb($gray,$gray,$gray)'>$safe</text>\n")
        }

        override fun box(x: Float, y: Float, width: Float, height: Float, radius: Float, gray: Int, stroke: Float?) {
            assertTrue("caja fuera: $x $y $width $height", x >= 0 && y >= 0 && x + width <= this.width && y + height <= this.height)
            val paint = if (stroke == null) "fill='rgb($gray,$gray,$gray)'" else "fill='none' stroke='rgb($gray,$gray,$gray)' stroke-width='$stroke'"
            out.append("<rect x='$x' y='$y' width='$width' height='$height' rx='$radius' $paint/>\n")
        }

        fun save(name: String) = File("build/standby").apply { mkdirs() }.resolve("$name.html").writeText(
            "<body style='margin:0'><svg xmlns='http://www.w3.org/2000/svg' width='$width' height='$height' font-family='Roboto, Arial'>$out</svg>"
        )
    }

    private val full = StandbyContent(
        today = LocalDate.of(2026, 12, 30), weekday = "Miércoles", month = "Diciembre 2026", weekLabel = "Semana 53",
        weekStart = DayOfWeek.MONDAY, dayLetters = listOf("L", "M", "X", "J", "V", "S", "D"),
        mission = "Vivir con integridad, aprender cada día y ayudar a que las personas que quiero y con las que trabajo crezcan.",
        values = "Integridad  ·  Familia  ·  Aprendizaje  ·  Servicio",
        rocks = Rocks(
            "PIEDRAS DE LA SEMANA",
            listOf(
                Rock("Terminar la propuesta del proyecto", "Profesional · jue 31"), Rock("Cena en familia", "Familia · vie 1"),
                Rock("Leer dos capítulos del libro de liderazgo que quedó pendiente", "Aprendizaje · dom 3"),
                Rock("Correr 5 km", "Afilar la sierra · mar 29", done = true),
            ),
            "Todavía no eliges las piedras grandes de esta semana", "1/4",
        ),
        day = Day(
            agendaTitle = "AGENDA", agendaCount = "9 eventos", allDay = listOf("Pagar el recibo de la luz", "Vacaciones"), earlier = "3 anteriores",
            events = listOf(
                Event("13:00", "Comida con el equipo de trabajo"), Event("18:00", "Cena"), Event("20:00", "Cierre del día"), Event("22:15", "Preparar el descanso"),
            ),
            agendaEmpty = "Nada previsto para hoy", tasksTitle = "TAREAS", tasksCount = "5 pendientes",
            tasks = listOf(
                Task("A1", "Índice de la propuesta"), Task("A2", "Comprar los boletos de avión"), Task("B1", "Estudiar portugués"),
                Task("", "Entrenamiento"), Task("", "Beber 2 litros de agua"),
            ),
            tasksEmpty = "Sin tareas para hoy", doneText = "2 hechas", done = 2, total = 7, progress = "2 de 7 hechas",
        ),
        moreFormat = "+%d más",
    )

    private fun draw(content: StandbyContent, name: String, width: Float = 930f, height: Float = 1240f): SvgCanvas =
        SvgCanvas(width, height).also { drawStandby(content, "Actualizado 12:10 · BooxCal", it); it.save(name) }

    private fun SvgCanvas.assertClean() {
        placed.forEach {
            assertTrue("fuera de la hoja: $it", it.left >= 0 && it.right <= width && it.top >= 0 && it.baseline <= height)
        }
        for (a in placed) for (b in placed) if (a !== b) assertFalse(
            "se pisan: $a y $b",
            a.left < b.right - 0.5f && b.left < a.right - 0.5f && a.top < b.baseline - 0.5f && b.top < a.baseline - 0.5f,
        )
    }

    private val longText = "Una cosa bastante larga para que haya que recortarla"
    private fun manyRocks(n: Int) = List(n) { Rock("$longText, número $it", "Un rol de nombre muy pero muy largo · mié 30") }
    private fun Day.crowded(n: Int) = copy(
        allDay = List(3) { longText }, events = List(n) { Event("10:%02d".format(it), longText) }, tasks = List(n) { Task(if (it < 9) "B${it + 1}" else "", longText) },
    )
    private val emptyDay = full.day!!.copy(
        agendaCount = "", allDay = emptyList(), earlier = null, events = emptyList(), tasksCount = "", tasks = emptyList(), doneText = null, done = 0, total = 0,
    )

    @Test
    fun `una semana normal cabe entera`() {
        val canvas = draw(full, "normal")
        canvas.assertClean()
        val day = full.day!!
        for (text in full.rocks.lines.map { it.text } + day.events.map { it.title } + day.tasks.map { it.title } + day.allDay.first() + day.earlier!! + "✓  ${day.doneText}") {
            assertTrue(text, canvas.placed.any { it.text.startsWith(text.take(8)) })
        }
        assertFalse(canvas.placed.any { it.text.endsWith("más") })
        // El pie es del sistema: batería y «Pulsa el botón de encendido».
        assertTrue(canvas.placed.all { it.baseline <= canvas.height * 0.94f })
    }

    @Test
    fun `nada se pisa ni se sale con poco, con mucho o en otras pantallas`() {
        val long = full.copy(
            mission = "${full.mission} ".repeat(6), values = "${full.values}  ·  ".repeat(4),
            rocks = full.rocks.copy(lines = manyRocks(12)), day = full.day!!.crowded(20),
        )
        val empty = full.copy(mission = "", values = "", rocks = full.rocks.copy(lines = emptyList(), count = ""), day = emptyDay)
        val cases = mapOf(
            "mucho" to long, "vacia" to empty, "sin-dia" to long.copy(day = null), "solo-dia" to long.copy(rocks = empty.rocks),
            "solo-tareas" to full.copy(day = emptyDay.copy(tasks = long.day!!.tasks)), "todo-hecho" to full.copy(day = emptyDay.copy(doneText = "7 hechas", done = 7, total = 7)),
        )
        for ((name, content) in cases) {
            draw(content, name).assertClean()
            // 16:10 y teléfono: más altas y estrechas que las 4:3.
            draw(content, "$name-16x10", 1200f, 1920f).assertClean()
            draw(content, "$name-movil", 824f, 1648f).assertClean()
        }
    }

    @Test
    fun `lo que no cabe se cuenta en cada columna`() {
        val canvas = draw(full.copy(day = full.day!!.crowded(20)), "contar")
        val times = canvas.placed.count { it.text.startsWith("10:") }
        val labels = canvas.placed.count { it.text.matches(Regex("B\\d")) }
        assertEquals(setOf("+${20 - times} más", "+${20 - labels} más"), canvas.placed.map { it.text }.filter { it.endsWith("más") }.toSet())
        // Lo hecho cede su sitio a lo pendiente.
        assertFalse(canvas.placed.any { it.text.startsWith("✓  ") })
    }

    @Test
    fun `los meses de seis semanas no tocan la mision`() {
        draw(full.copy(today = LocalDate.of(2027, 5, 31)), "seis-semanas").assertClean()
    }
}
