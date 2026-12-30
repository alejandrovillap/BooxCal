package com.weto.booxcal.standby

import java.time.DayOfWeek
import java.time.LocalDate

/** Todo lo que sale en la pantalla de reposo, ya en texto. Si no cambia, no se repinta. */
data class StandbyContent(
    val today: LocalDate,
    val weekday: String,
    val month: String,
    val weekStart: DayOfWeek,
    /** Inicial de cada día, empezando por [weekStart]. */
    val dayLetters: List<String>,
    val mission: String,
    val values: String,
    val rocks: Section,
    /** Null si no se quiere enseñar el día. */
    val day: Section?,
    /** «+%d más», para lo que no cabe. */
    val moreFormat: String,
) {
    data class Section(val title: String, val lines: List<Line>, val empty: String, val count: String = "")
    data class Line(val lead: String, val text: String, val detail: String = "", val done: Boolean = false)
}

/** Lo justo para dibujar: así el diseño se prueba sin tablet. */
interface StandbyCanvas {
    val width: Float
    val height: Float
    fun measure(text: String, size: Float, bold: Boolean): Float
    fun text(text: String, x: Float, baseline: Float, size: Float, bold: Boolean, gray: Int)
    fun line(x1: Float, x2: Float, y: Float, thickness: Float, gray: Int)
    fun box(x: Float, y: Float, width: Float, height: Float)
}

private const val BLACK = 0
private const val GRAPHITE = 70
private const val PALE = 150

/**
 * Pantalla de reposo: la fecha y el mes, la misión, las piedras de la semana,
 * el día y los valores. No lleva hora: la imagen queda fija mientras la tablet
 * duerme y enseñaría una hora falsa.
 */
fun drawStandby(content: StandbyContent, canvas: StandbyCanvas) = with(canvas) {
    val u = width / 100f
    val left = 7 * u
    val right = width - left

    // Fecha a la izquierda, mes a la derecha.
    text(content.weekday, left, 11 * u, fit(content.weekday, 4.6f * u, 40 * u, true), true, BLACK)
    text(content.today.dayOfMonth.toString(), left - 0.7f * u, 26.5f * u, 17 * u, true, BLACK)
    text(content.month, left, 33 * u, fit(content.month, 3.7f * u, 40 * u, false), false, GRAPHITE)
    month(content, 52 * u, right, 9.5f * u, u)

    var y = 38.5f * u
    line(left, right, y, 0.3f * u, BLACK)

    val mission = wrap(content.mission, 3.3f * u, right - left, 4)
    if (mission.isNotEmpty()) {
        y += 1.6f * u
        mission.forEach { y += 4.5f * u; text(it, left, y, 3.3f * u, false, BLACK) }
        y += 2.8f * u
        line(left, right, y, 0.15f * u, PALE)
    }

    var bottom = height - 6 * u
    val values = ellipsize(content.values, 3 * u, right - left, true)
    if (values.isNotEmpty()) {
        text(values, left + (right - left - measure(values, 3 * u, true)) / 2, bottom, 3 * u, true, BLACK)
        bottom -= 4.8f * u
        line(left, right, bottom, 0.15f * u, PALE)
        bottom -= 1.5f * u
    }

    // Las filas que caben se reparten: lo que a una sección le sobra es de la otra.
    val day = content.day
    val sections = if (day == null) 1 else 2
    val slots = ((bottom - y - sections * HEADING * u) / (ROW * u)).toInt().coerceAtLeast(sections)
    val rockNeed = content.rocks.lines.size.coerceAtLeast(1)
    val dayNeed = day?.lines?.size?.coerceAtLeast(1) ?: 0
    val rockRows = minOf(rockNeed, maxOf(slots - dayNeed, if (day == null) slots else slots / 2))
    y = section(content.rocks, rockRows, content.moreFormat, left, right, y, u)
    if (day != null) section(day, minOf(dayNeed, slots - rockRows), content.moreFormat, left, right, y, u)
}

private const val HEADING = 7.2f
private const val ROW = 4.4f

private fun StandbyCanvas.section(
    section: StandbyContent.Section, rows: Int, moreFormat: String, left: Float, right: Float, top: Float, u: Float,
): Float {
    val size = 2.9f * u
    var y = top + 5.6f * u
    text(section.title, left, y, 2.5f * u, true, GRAPHITE)
    if (section.count.isNotEmpty()) text(section.count, right - measure(section.count, 2.9f * u, true), y, 2.9f * u, true, BLACK)
    y = top + HEADING * u
    if (section.lines.isEmpty()) {
        text(ellipsize(section.empty, size, right - left, false), left, y + 3 * u, size, false, GRAPHITE)
        return y + ROW * u
    }
    val overflow = section.lines.size > rows
    val shown = section.lines.take(if (overflow) (rows - 1).coerceAtLeast(1) else rows)
    val hidden = section.lines.size - shown.size
    val leadWidth = shown.maxOf { measure(it.lead, size, true) } + 2 * u
    shown.forEachIndexed { index, line ->
        val base = y + 3 * u
        val gray = if (line.done) PALE else BLACK
        // Con un solo hueco, lo que falta se cuenta en la misma fila.
        val detail = if (hidden > 0 && rows == 1 && index == 0) moreFormat.format(hidden) else line.detail
        val shownDetail = ellipsize(detail, 2.5f * u, 30 * u, false)
        val detailWidth = if (shownDetail.isEmpty()) 0f else measure(shownDetail, 2.5f * u, false) + 2 * u
        text(line.lead, left, base, size, true, gray)
        text(ellipsize(line.text, size, right - left - leadWidth - detailWidth, false), left + leadWidth, base, size, false, gray)
        if (shownDetail.isNotEmpty()) {
            text(shownDetail, right - detailWidth + 2 * u, base, 2.5f * u, false, if (line.done) PALE else GRAPHITE)
        }
        y += ROW * u
    }
    if (hidden > 0 && rows > 1) {
        text(moreFormat.format(hidden), left + leadWidth, y + 3 * u, 2.5f * u, false, GRAPHITE)
        y += ROW * u
    }
    return y
}

private fun StandbyCanvas.month(content: StandbyContent, left: Float, right: Float, top: Float, u: Float) {
    val cell = (right - left) / 7
    fun centered(text: String, column: Int, y: Float, size: Float, bold: Boolean, gray: Int) =
        text(text, left + cell * column + (cell - measure(text, size, bold)) / 2, y, size, bold, gray)

    content.dayLetters.forEachIndexed { i, letter -> centered(letter, i, top, 2.1f * u, true, GRAPHITE) }
    val first = content.today.withDayOfMonth(1)
    val offset = (first.dayOfWeek.value - content.weekStart.value + 7) % 7
    for (number in 1..content.today.lengthOfMonth()) {
        val index = offset + number - 1
        val y = top + (index / 7 + 1) * 4.3f * u
        val isToday = number == content.today.dayOfMonth
        if (isToday) box(left + cell * (index % 7) + (cell - 5 * u) / 2, y - 2.95f * u, 5 * u, 3.9f * u)
        centered(number.toString(), index % 7, y, 2.5f * u, isToday, if (isToday) 255 else BLACK)
    }
}

/** El tamaño pedido, o el que haga falta para que quepa. */
private fun StandbyCanvas.fit(text: String, size: Float, max: Float, bold: Boolean): Float =
    size * minOf(1f, max / measure(text, size, bold).coerceAtLeast(1f))

internal fun StandbyCanvas.ellipsize(text: String, size: Float, max: Float, bold: Boolean): String {
    if (measure(text, size, bold) <= max) return text
    var end = text.length
    while (end > 0 && measure(text.take(end).trimEnd() + "…", size, bold) > max) {
        end = text.offsetByCodePoints(end, -1)
    }
    return text.take(end).trimEnd() + "…"
}

internal fun StandbyCanvas.wrap(text: String, size: Float, max: Float, maxLines: Int): List<String> {
    val words = text.split(Regex("""\s+""")).filter { it.isNotEmpty() }
    val lines = mutableListOf<String>()
    var next = 0
    while (next < words.size && lines.size < maxLines) {
        var line = words[next++]
        while (next < words.size && measure("$line ${words[next]}", size, false) <= max) line += " " + words[next++]
        if (lines.size == maxLines - 1 && next < words.size) line += " " + words.drop(next).joinToString(" ")
        lines += ellipsize(line, size, max, false)
    }
    return lines
}
