package com.weto.booxcal.standby

import com.weto.booxcal.standby.StandbyFont.BOLD
import com.weto.booxcal.standby.StandbyFont.LIGHT
import com.weto.booxcal.standby.StandbyFont.NORMAL
import java.time.DayOfWeek
import java.time.LocalDate

/** Todo lo que sale en la pantalla de reposo, ya en texto. Si no cambia, no se repinta. */
data class StandbyContent(
    val today: LocalDate,
    val weekday: String,
    val month: String,
    val weekLabel: String,
    val weekStart: DayOfWeek,
    /** Inicial de cada día, empezando por [weekStart]. */
    val dayLetters: List<String>,
    val mission: String,
    val values: String,
    val rocks: Rocks,
    /** Null si no se quiere enseñar el día. */
    val day: Day?,
    /** «+%d más», para lo que no cabe. */
    val moreFormat: String,
) {
    data class Rocks(val title: String, val lines: List<Rock>, val empty: String, val count: String = "")
    data class Rock(val text: String, val detail: String = "", val done: Boolean = false)

    data class Day(
        val agendaTitle: String,
        val agendaCount: String,
        val allDay: List<String>,
        /** «5 anteriores»: lo que ya pasó se cuenta, no se lista. */
        val earlier: String?,
        val events: List<Event>,
        val agendaEmpty: String,
        val tasksTitle: String,
        val tasksCount: String,
        val tasks: List<Task>,
        val tasksEmpty: String,
        val doneText: String?,
        val done: Int,
        val total: Int,
        val progress: String,
    )
    data class Event(val time: String, val title: String)
    /** [label]: «A1», o vacío sin prioridad. */
    data class Task(val label: String, val title: String)
}

enum class StandbyFont { LIGHT, NORMAL, BOLD }

/** Lo justo para dibujar: así el diseño se prueba sin tablet. */
interface StandbyCanvas {
    val width: Float
    val height: Float
    fun measure(text: String, size: Float, font: StandbyFont): Float
    fun text(text: String, x: Float, baseline: Float, size: Float, font: StandbyFont, gray: Int)
    /** Rectángulo de esquinas redondas, relleno o solo el borde de grosor [stroke]. */
    fun box(x: Float, y: Float, width: Float, height: Float, radius: Float, gray: Int, stroke: Float? = null)
}

private const val BLACK = 0
private const val GRAPHITE = 70
private const val PALE = 150
private const val WHITE = 255

private const val HEADING = 7.6f
private const val ROW = 4.6f
private const val TEXT = 2.9f
private const val SMALL = 2.4f

/** El Boox pinta encima, al pie, la batería y «Pulsa el botón de encendido». */
private const val SYSTEM_FOOTER = 8.5f

/**
 * Pantalla de reposo: la fecha y el mes, la misión, las piedras de la semana,
 * la agenda y las tareas de hoy en dos columnas, y los valores. No lleva reloj:
 * la imagen queda fija mientras la tablet duerme. En su lugar, [stamp] dice de
 * cuándo es.
 */
fun drawStandby(content: StandbyContent, stamp: String, canvas: StandbyCanvas) = with(canvas) {
    val u = width / 100f
    val left = 7 * u
    val right = width - left

    val number = content.today.dayOfMonth.toString()
    text(number, left - 0.8f * u, 21 * u, 17 * u, LIGHT, BLACK)
    val beside = left + measure(number, 17 * u, LIGHT) + 2 * u
    val room = 55 * u - beside
    text(content.weekday, beside, 12.6f * u, fit(content.weekday, 4.6f * u, room, BOLD), BOLD, BLACK)
    text(content.month, beside, 20.6f * u, fit(content.month, 3.2f * u, room, NORMAL), NORMAL, GRAPHITE)
    text(content.weekLabel, left, 30.5f * u, 2.6f * u, NORMAL, GRAPHITE)
    month(content, 57 * u, right, 9 * u, u)

    var y = 34.5f * u
    rule(left, right, y, 0.3f * u, BLACK)

    val mission = wrap(content.mission, 3.2f * u, right - left, 4)
    if (mission.isNotEmpty()) {
        y += 1.6f * u
        mission.forEach { y += 4.4f * u; text(it, left, y, 3.2f * u, NORMAL, BLACK) }
        y += 1.6f * u
    }

    val bottom = footer(content, stamp, left, right, u)

    // Las filas que caben se reparten: lo que a las piedras les sobra es del día.
    val day = content.day
    val agenda = day?.let { agendaRows(it) }.orEmpty()
    val tasks = day?.let { taskRows(it) }.orEmpty()
    val sections = if (day == null) 1 else 2
    val slots = ((bottom - y - sections * HEADING * u) / (ROW * u)).toInt().coerceAtLeast(sections)
    val rockNeed = content.rocks.lines.size.coerceAtLeast(1)
    val dayNeed = maxOf(agenda.size, tasks.size)
    val rockRows = minOf(rockNeed, maxOf(slots - dayNeed, if (day == null) slots else (slots * 2 / 5).coerceAtLeast(1)))
    y = rocks(content, rockRows, left, right, y, u)
    if (day != null) {
        val rows = minOf(dayNeed, slots - rockRows)
        val gutter = left + (right - left) * 0.54f
        heading(day.agendaTitle, day.agendaCount, left, gutter - 2 * u, y, u)
        heading(day.tasksTitle, day.tasksCount, gutter + 2 * u, right, y, u)
        val top = y + HEADING * u
        box(gutter, top, 0.15f * u, rows * ROW * u, 0f, PALE)
        column(agenda, rows, content.moreFormat, left, gutter - 2 * u, top, u)
        column(tasks, rows, content.moreFormat, gutter + 2 * u, right, top, u)
    }
}

/** Una fila de columna. Las que [counts] entran en «+3 más» si no caben. */
private class Row(val counts: Boolean, val draw: StandbyCanvas.(left: Float, right: Float, base: Float, u: Float) -> Unit)

private fun note(text: String) = Row(counts = false) { left, right, base, u ->
    text(ellipsize(text, SMALL * u, right - left, NORMAL), left, base, SMALL * u, NORMAL, GRAPHITE)
}

private const val TIME_WIDTH = 9f

private fun agendaRows(day: StandbyContent.Day): List<Row> = buildList {
    if (day.allDay.isNotEmpty()) add(Row(counts = false) { left, right, base, u ->
        val rest = if (day.allDay.size > 1) "+${day.allDay.size - 1}" else ""
        val restWidth = if (rest.isEmpty()) 0f else measure(rest, SMALL * u, NORMAL) + 1.5f * u
        val title = ellipsize(day.allDay.first(), 2.5f * u, right - left - restWidth - 3 * u, BOLD)
        val chip = measure(title, 2.5f * u, BOLD) + 3 * u
        box(left, base - 2.9f * u, chip, 4 * u, 2 * u, GRAPHITE, stroke = 0.2f * u)
        text(title, left + 1.5f * u, base, 2.5f * u, BOLD, BLACK)
        if (rest.isNotEmpty()) text(rest, left + chip + 1.5f * u, base, SMALL * u, NORMAL, GRAPHITE)
    })
    day.earlier?.let { earlier ->
        add(Row(counts = false) { left, right, base, u ->
            val x = left + TIME_WIDTH * u
            text(ellipsize(earlier, SMALL * u, right - x, NORMAL), x, base, SMALL * u, NORMAL, GRAPHITE)
        })
    }
    day.events.forEach { event ->
        add(Row(counts = true) { left, right, base, u ->
            val x = left + TIME_WIDTH * u
            text(event.time, left, base, fit(event.time, TEXT * u, (TIME_WIDTH - 1) * u, BOLD), BOLD, BLACK)
            text(ellipsize(event.title, TEXT * u, right - x, NORMAL), x, base, TEXT * u, NORMAL, BLACK)
        })
    }
    if (day.events.isEmpty() && day.allDay.isEmpty()) add(note(day.agendaEmpty))
}

private fun taskRows(day: StandbyContent.Day): List<Row> = buildList {
    day.tasks.forEach { task ->
        add(Row(counts = true) { left, right, base, u ->
            // Con prioridad, la casilla la lleva dentro; la A1, en negro, como en la app.
            val top = task.label == "A1"
            box(left, base - 2.6f * u, 4 * u, 3.3f * u, 0.7f * u, if (top) BLACK else GRAPHITE, if (top) null else 0.2f * u)
            val size = fit(task.label.ifEmpty { "A" }, 2.2f * u, 3.2f * u, BOLD)
            if (task.label.isNotEmpty()) {
                text(task.label, left + (4 * u - measure(task.label, size, BOLD)) / 2, base - 0.15f * u, size, BOLD, if (top) WHITE else BLACK)
            }
            val x = left + 5.5f * u
            text(ellipsize(task.title, TEXT * u, right - x, NORMAL), x, base, TEXT * u, NORMAL, BLACK)
        })
    }
    if (day.tasks.isEmpty()) add(note(day.tasksEmpty))
    day.doneText?.let { add(note("✓  $it")) }
}

private fun StandbyCanvas.column(all: List<Row>, rows: Int, moreFormat: String, left: Float, right: Float, top: Float, u: Float) {
    var shown = all
    if (all.size > rows) {
        // Lo hecho es lo primero que sobra; después se cuenta lo que no cabe.
        shown = all.dropLastWhile { !it.counts }
        if (shown.size > rows) {
            val kept = shown.take((rows - 1).coerceAtLeast(0))
            shown = kept + note(moreFormat.format(shown.drop(kept.size).count { it.counts }))
        }
    }
    shown.forEachIndexed { i, row -> row.draw(this, left, right, top + (i * ROW + 3.1f) * u, u) }
}

private fun StandbyCanvas.heading(title: String, count: String, left: Float, right: Float, top: Float, u: Float) {
    val base = top + 5.2f * u
    val countWidth = measure(count, SMALL * u, NORMAL)
    text(ellipsize(title, 2.3f * u, right - left - countWidth - 1.5f * u, BOLD), left, base, 2.3f * u, BOLD, BLACK)
    text(count, right - countWidth, base, SMALL * u, NORMAL, GRAPHITE)
    rule(left, right, base + 1.2f * u, 0.15f * u, GRAPHITE)
}

private fun StandbyCanvas.rocks(content: StandbyContent, rows: Int, left: Float, right: Float, top: Float, u: Float): Float {
    val section = content.rocks
    heading(section.title, section.count, left, right, top, u)
    val lines = if (section.lines.isEmpty()) listOf(note(section.empty)) else section.lines.map { rock ->
        Row(counts = true) { l, r, base, u ->
            val gray = if (rock.done) PALE else BLACK
            val detail = ellipsize(rock.detail, SMALL * u, 32 * u, NORMAL)
            val detailWidth = measure(detail, SMALL * u, NORMAL)
            val x = l + 4 * u
            text(if (rock.done) "✓" else "◆", l, base, TEXT * u, BOLD, gray)
            text(ellipsize(rock.text, TEXT * u, r - detailWidth - 2 * u - x, NORMAL), x, base, TEXT * u, NORMAL, gray)
            text(detail, r - detailWidth, base, SMALL * u, NORMAL, if (rock.done) PALE else GRAPHITE)
        }
    }
    column(lines, rows, content.moreFormat, left, right, top + HEADING * u, u)
    return top + (HEADING + rows * ROW) * u
}

/** Los valores, el avance del día y de cuándo es la imagen. Devuelve dónde acaba el sitio libre. */
private fun StandbyCanvas.footer(content: StandbyContent, stamp: String, left: Float, right: Float, u: Float): Float {
    var y = height - SYSTEM_FOOTER * u
    val stampWidth = measure(stamp, 2.1f * u, NORMAL)
    text(stamp, right - stampWidth, y, 2.1f * u, NORMAL, GRAPHITE)
    val day = content.day
    if (day != null && day.total > 0) {
        val bar = 16 * u
        box(left, y - 1.6f * u, bar, 1.6f * u, 0.8f * u, GRAPHITE, stroke = 0.2f * u)
        if (day.done > 0) box(left, y - 1.6f * u, maxOf(bar * day.done / day.total, 1.6f * u), 1.6f * u, 0.8f * u, BLACK)
        val x = left + bar + 2 * u
        text(ellipsize(day.progress, SMALL * u, right - stampWidth - 2 * u - x, BOLD), x, y, SMALL * u, BOLD, BLACK)
    }
    y -= 4.6f * u
    val values = ellipsize(content.values, 2.7f * u, right - left, BOLD)
    if (values.isNotEmpty()) {
        text(values, left + (right - left - measure(values, 2.7f * u, BOLD)) / 2, y, 2.7f * u, BOLD, BLACK)
        y -= 4.4f * u
    }
    rule(left, right, y, 0.15f * u, PALE)
    return y - u
}

private fun StandbyCanvas.rule(x1: Float, x2: Float, y: Float, thickness: Float, gray: Int) =
    box(x1, y, x2 - x1, thickness.coerceAtLeast(1f), 0f, gray)

private fun StandbyCanvas.month(content: StandbyContent, left: Float, right: Float, top: Float, u: Float) {
    val cell = (right - left) / 7
    fun centered(text: String, column: Int, y: Float, size: Float, font: StandbyFont, gray: Int) =
        text(text, left + cell * column + (cell - measure(text, size, font)) / 2, y, size, font, gray)

    content.dayLetters.forEachIndexed { i, letter -> centered(letter, i, top, 1.9f * u, BOLD, GRAPHITE) }
    val first = content.today.withDayOfMonth(1)
    val offset = (first.dayOfWeek.value - content.weekStart.value + 7) % 7
    for (number in 1..content.today.lengthOfMonth()) {
        val index = offset + number - 1
        val y = top + (index / 7 + 1) * 3.8f * u
        val isToday = number == content.today.dayOfMonth
        if (isToday) box(left + cell * (index % 7) + (cell - 3.6f * u) / 2, y - 2.6f * u, 3.6f * u, 3.6f * u, 1.8f * u, BLACK)
        centered(number.toString(), index % 7, y, 2.2f * u, if (isToday) BOLD else NORMAL, if (isToday) WHITE else BLACK)
    }
}

/** El tamaño pedido, o el que haga falta para que quepa. */
private fun StandbyCanvas.fit(text: String, size: Float, max: Float, font: StandbyFont): Float =
    size * minOf(1f, max / measure(text, size, font).coerceAtLeast(1f))

internal fun StandbyCanvas.ellipsize(text: String, size: Float, max: Float, font: StandbyFont): String {
    if (measure(text, size, font) <= max) return text
    var end = text.length
    while (end > 0 && measure(text.take(end).trimEnd() + "…", size, font) > max) {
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
        while (next < words.size && measure("$line ${words[next]}", size, NORMAL) <= max) line += " " + words[next++]
        if (lines.size == maxLines - 1 && next < words.size) line += " " + words.drop(next).joinToString(" ")
        lines += ellipsize(line, size, max, NORMAL)
    }
    return lines
}
