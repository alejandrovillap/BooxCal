package com.weto.booxcal.standby

import com.weto.booxcal.standby.StandbyContent.Line
import com.weto.booxcal.standby.StandbyContent.Section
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

        override fun measure(text: String, size: Float, bold: Boolean): Float =
            text.sumOf { c -> if (c in "il.,:;·|'  ") 0.3 else if (c.isUpperCase() || c in "mw—…") 0.72 else 0.56 }.toFloat() * size

        override fun text(text: String, x: Float, baseline: Float, size: Float, bold: Boolean, gray: Int) {
            placed += Placed(text, x, x + measure(text, size, bold), baseline - size * 0.75f, baseline)
            val safe = text.replace("&", "&amp;").replace("<", "&lt;")
            out.append("<text x='$x' y='$baseline' font-size='$size' font-weight='${if (bold) 700 else 400}' fill='rgb($gray,$gray,$gray)'>$safe</text>\n")
        }

        override fun line(x1: Float, x2: Float, y: Float, thickness: Float, gray: Int) {
            out.append("<rect x='$x1' y='$y' width='${x2 - x1}' height='$thickness' fill='rgb($gray,$gray,$gray)'/>\n")
        }

        override fun box(x: Float, y: Float, width: Float, height: Float) {
            out.append("<rect x='$x' y='$y' width='$width' height='$height' rx='${height / 5}'/>\n")
        }

        fun save(name: String) = File("build/standby").apply { mkdirs() }.resolve("$name.html").writeText(
            "<body style='margin:0'><svg xmlns='http://www.w3.org/2000/svg' width='$width' height='$height' font-family='Roboto, Arial'>$out</svg>"
        )
    }

    private val full = StandbyContent(
        today = LocalDate.of(2026, 12, 30), weekday = "Miércoles", month = "Diciembre 2026",
        weekStart = DayOfWeek.MONDAY, dayLetters = listOf("L", "M", "X", "J", "V", "S", "D"),
        mission = "Vivir con integridad, aprender cada día y ayudar a que las personas que quiero y con las que trabajo crezcan.",
        values = "Integridad  ·  Familia  ·  Aprendizaje  ·  Servicio",
        rocks = Section(
            "PIEDRAS DE LA SEMANA",
            listOf(
                Line("◆", "Terminar la propuesta del proyecto", "Profesional · jue 31"), Line("◆", "Cena en familia", "Familia · vie 1"),
                Line("◆", "Leer dos capítulos del libro de liderazgo que quedó pendiente", "Aprendizaje · dom 3"),
                Line("✓", "Correr 5 km", "Afilar la sierra · mar 29", done = true),
            ),
            "Todavía no eliges las piedras grandes de esta semana", "1/4",
        ),
        day = Section(
            "HOY",
            listOf(
                Line("•", "Vacaciones", "Todo el día"), Line("09:00", "Mi A1 del día"), Line("18:00", "Llamada con el equipo"),
                Line("A1", "Escribir el índice de la propuesta"), Line("B1", "Comprar los boletos"), Line("–", "Beber 2 litros de agua"),
            ),
            "Nada previsto para hoy",
        ),
        moreFormat = "+%d más",
    )

    private fun draw(content: StandbyContent, name: String, width: Float = 930f, height: Float = 1240f): SvgCanvas =
        SvgCanvas(width, height).also { drawStandby(content, it); it.save(name) }

    private fun SvgCanvas.assertClean() {
        placed.forEach {
            assertTrue("fuera de la hoja: $it", it.left >= 0 && it.right <= width && it.top >= 0 && it.baseline <= height)
        }
        for (a in placed) for (b in placed) if (a !== b) assertFalse(
            "se pisan: $a y $b",
            a.left < b.right - 0.5f && b.left < a.right - 0.5f && a.top < b.baseline - 0.5f && b.top < a.baseline - 0.5f,
        )
    }

    private fun many(n: Int) = List(n) { Line("◆", "Una piedra bastante larga para que haya que recortarla, número $it", "Un rol de nombre largo · mié 30") }

    @Test
    fun `una semana normal cabe entera`() {
        val canvas = draw(full, "normal")
        canvas.assertClean()
        for (line in full.rocks.lines + full.day!!.lines) assertTrue(line.text, canvas.placed.any { it.text.startsWith(line.text.take(8)) })
        assertFalse(canvas.placed.any { it.text.startsWith("+") })
    }

    @Test
    fun `nada se pisa ni se sale con poco, con mucho o en otras pantallas`() {
        val long = full.copy(
            mission = full.mission.repeat(6), values = full.values.repeat(4),
            rocks = full.rocks.copy(lines = many(12)), day = full.day!!.copy(lines = many(20)),
        )
        val empty = full.copy(mission = "", values = "", rocks = full.rocks.copy(lines = emptyList(), count = ""), day = full.day.copy(lines = emptyList()))
        val cases = mapOf("mucho" to long, "vacia" to empty, "sin-dia" to long.copy(day = null), "solo-dia" to long.copy(rocks = empty.rocks))
        for ((name, content) in cases) {
            draw(content, name).assertClean()
            // 16:10 y teléfono: más altas y estrechas que las 4:3.
            draw(content, "$name-16x10", 1200f, 1920f).assertClean()
            draw(content, "$name-movil", 824f, 1648f).assertClean()
        }
    }

    @Test
    fun `lo que no cabe se cuenta`() {
        val canvas = draw(full.copy(day = full.day!!.copy(lines = many(20))), "contar")
        val shown = canvas.placed.count { it.text.startsWith("Una piedra") }
        assertEquals("+${20 - shown} más", canvas.placed.last { it.text.startsWith("+") }.text)
    }

    @Test
    fun `los meses de seis semanas no tocan la mision`() {
        draw(full.copy(today = LocalDate.of(2027, 5, 31)), "seis-semanas").assertClean()
    }
}
