package com.weto.booxcal.ui.home

import com.weto.booxcal.ui.theme.Glyph
import com.weto.booxcal.ui.theme.EinkGlyph
import com.weto.booxcal.domain.usecase.foldablePast
import androidx.compose.runtime.setValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.getValue
import com.weto.booxcal.ui.planner.eventLabel
import com.weto.booxcal.ui.planner.taskLabel
import com.weto.booxcal.domain.planner.link
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.weto.booxcal.data.local.dao.EventWithCalendar
import com.weto.booxcal.data.local.dao.TaskWithList
import com.weto.booxcal.domain.planner.planner
import com.weto.booxcal.ui.planner.PlannerBadge
import com.weto.booxcal.data.local.entity.InkNoteEntity
import com.weto.booxcal.ink.StrokeCodec
import com.weto.booxcal.ui.ink.InkPreview
import com.weto.booxcal.ui.theme.Eink
import com.weto.booxcal.ui.theme.EinkCardHeader
import com.weto.booxcal.ui.theme.EinkDivider
import com.weto.booxcal.ui.theme.EinkPalette
import com.weto.booxcal.ui.theme.EinkRadioCheck
import com.weto.booxcal.ui.theme.HairlineWidth
import com.weto.booxcal.ui.theme.einkClickable
import com.weto.booxcal.util.resolveDateTime
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import androidx.compose.ui.res.stringResource
import com.weto.booxcal.R
import com.weto.booxcal.util.rememberDateFormat
import com.weto.booxcal.util.rememberLocale

private val clock: DateTimeFormatter = DateTimeFormatter.ofPattern("HH:mm")

/** Una fila de la tarjeta: rótulo de grupo o elemento. */
private sealed class DayItem {
    data class Header(val title: String, val count: Int) : DayItem()
    /** Lo que ya acabó hoy, plegado en una fila. */
    data class Earlier(val count: Int) : DayItem()
    data class Event(val row: EventWithCalendar) : DayItem()
    data class Task(val row: TaskWithList) : DayItem()
    data class Note(val note: InkNoteEntity) : DayItem()
}

/**
 * Lo que tiene el día elegido en el calendario de al lado: sus eventos, los
 * recordatorios que vencen ese día y sus notas manuscritas, cada grupo bajo
 * su rótulo. Lo que ya esté listado en el módulo de abajo no llega aquí.
 *
 * Paginado, no desplazable: en e-ink desplazar una lista cuesta un refresco
 * continuo y deja fantasmas. Pasar página repinta una sola vez.
 */
@Composable
fun ColumnScope.DayItemsCard(
    events: List<EventWithCalendar>,
    tasks: List<TaskWithList>,
    notes: List<InkNoteEntity>,
    date: LocalDate,
    zone: ZoneId,
    onOpenEvent: (Long) -> Unit,
    onOpenTask: (Long) -> Unit,
    onToggleTask: (Long, Boolean) -> Unit,
    onOpenNote: (InkNoteEntity) -> Unit,
    onNewEvent: () -> Unit,
) {
    val eventsLabel = stringResource(R.string.common_events)
    val remindersLabel = stringResource(R.string.common_reminders)
    val notesLabel = stringResource(R.string.common_notes)
    var showPast by remember(date) { mutableStateOf(false) }
    val past = if (date == LocalDate.now()) foldablePast(events, System.currentTimeMillis()).map { it.event.id }.toSet() else emptySet()
    // Con un solo grupo el rótulo no aporta nada.
    val labelled = listOf(events, tasks, notes).count { it.isNotEmpty() } > 1
    val items = remember(events, tasks, notes, eventsLabel, past, showPast) {
        buildList {
            if (events.isNotEmpty()) {
                if (labelled) add(DayItem.Header(eventsLabel, events.size))
                if (past.isNotEmpty()) add(DayItem.Earlier(past.size))
                events.filter { showPast || it.event.id !in past }.forEach { add(DayItem.Event(it)) }
            }
            if (tasks.isNotEmpty()) {
                if (labelled) add(DayItem.Header(remindersLabel, tasks.size))
                tasks.forEach { add(DayItem.Task(it)) }
            }
            if (notes.isNotEmpty()) {
                if (labelled) add(DayItem.Header(notesLabel, notes.size))
                notes.forEach { add(DayItem.Note(it)) }
            }
        }
    }
    val total = events.size + tasks.size + notes.size

    EinkCardHeader(
        title = stringResource(R.string.day_items_title, date.format(rememberDateFormat(R.string.pattern_day_month)).replace(".", "")),
        trailing = {
            Text(
                text = if (total == 0) "" else "$total",
                style = MaterialTheme.typography.labelMedium,
                color = Eink.Graphite,
            )
        },
    )

    Column(Modifier.weight(1f).fillMaxWidth()) {
        if (items.isEmpty()) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(
                        text = stringResource(R.string.day_items_empty),
                        style = MaterialTheme.typography.bodyLarge,
                        color = Eink.Graphite,
                    )
                    Spacer(Modifier.height(8.dp))
                    Text(
                        text = stringResource(R.string.day_items_add_event),
                        style = MaterialTheme.typography.titleMedium,
                        color = Eink.Black,
                        modifier = Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .einkClickable(onClick = onNewEvent)
                            .padding(horizontal = 12.dp, vertical = 8.dp),
                    )
                }
            }
        } else {
            BoxWithConstraints(Modifier.fillMaxSize()) {
                // Everything fits: each row at its own height, no scroll.
                // Otherwise the rows share one height chosen so that the last
                // visible one is cut in half: that half row is what says,
                // without arrows or a counter, that there is more below.
                val natural = items.sumOf { it.naturalHeight.value.toDouble() }.dp
                val rowHeight: Dp? = if (natural <= maxHeight) {
                    null
                } else {
                    val fullRows = ((maxHeight - TARGET_ROW_HEIGHT / 2) / TARGET_ROW_HEIGHT).toInt().coerceAtLeast(1)
                    maxHeight / (fullRows + 0.5f)
                }
                LazyColumn(Modifier.fillMaxSize()) {
                    itemsIndexed(items, key = { _, item -> item.key }) { index, item ->
                        val rowModifier = if (rowHeight != null) Modifier.height(rowHeight) else Modifier
                        when (item) {
                            is DayItem.Header -> GroupLabel(item.title, item.count)
                            is DayItem.Earlier -> EarlierRow(item.count, showPast) { showPast = !showPast }
                            is DayItem.Event -> EventRow(item.row, zone, rowModifier) { onOpenEvent(item.row.event.id) }
                            is DayItem.Task -> TaskRow(
                                row = item.row,
                                modifier = rowModifier,
                                onToggle = { onToggleTask(item.row.task.id, it) },
                                onClick = { onOpenTask(item.row.task.id) },
                            )
                            is DayItem.Note -> NoteRow(item.note, zone, rowModifier) { onOpenNote(item.note) }
                        }
                        val next = items.getOrNull(index + 1)
                        // No line before a label: the label already separates.
                        if (next != null && next !is DayItem.Header && item !is DayItem.Header) {
                            EinkDivider(Modifier.padding(start = 14.dp, end = 14.dp))
                        }
                    }
                }
            }
        }
    }
}

/** A row's height when it is not being squeezed: what its content takes. */
private val DayItem.naturalHeight: Dp
    get() = when (this) {
        is DayItem.Header -> 28.dp
        is DayItem.Earlier -> 40.dp
        is DayItem.Event -> 52.dp
        is DayItem.Task -> 46.dp
        is DayItem.Note -> 50.dp
    }

private val DayItem.key: String
    get() = when (this) {
        is DayItem.Header -> "h-$title"
        is DayItem.Earlier -> "earlier"
        is DayItem.Event -> "e-${row.event.id}"
        is DayItem.Task -> "t-${row.task.id}"
        is DayItem.Note -> "n-${note.id}"
    }

/** The row height the squeeze aims for; the real one is what makes the last visible row a half. */
private val TARGET_ROW_HEIGHT = 48.dp

@Composable
private fun GroupLabel(title: String, count: Int, modifier: Modifier = Modifier) {
    Row(
        modifier
            .fillMaxWidth()
            .padding(horizontal = 14.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = title.uppercase(rememberLocale()),
            style = MaterialTheme.typography.labelMedium,
            fontWeight = FontWeight.Bold,
            color = Eink.Graphite,
            modifier = Modifier.weight(1f),
        )
        Text(
            text = "$count",
            style = MaterialTheme.typography.labelMedium,
            color = Eink.Slate,
        )
    }
}

@Composable
private fun EarlierRow(count: Int, expanded: Boolean, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().height(40.dp).einkClickable(onClick = onClick).padding(horizontal = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        EinkGlyph(if (expanded) Glyph.CaretDown else Glyph.CaretRight, size = 16.dp, tint = Eink.Graphite)
        Text(
            text = stringResource(R.string.standby_earlier_many, count),
            style = MaterialTheme.typography.labelLarge,
            color = Eink.Graphite,
            modifier = Modifier.padding(start = 6.dp),
        )
    }
}

@Composable
private fun EventRow(row: EventWithCalendar, zone: ZoneId, modifier: Modifier = Modifier, onClick: () -> Unit) {
    val event = row.event
    val accent = EinkPalette.forArgb(row.accentArgb)

    Row(
        modifier
            .fillMaxWidth()
            .einkClickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        // Barra de acento. Lleva el color del calendario, pero su función real
        // es marcar dónde empieza cada evento: funciona igual sin color.
        Box(
            Modifier
                .width(3.dp)
                .height(34.dp)
                .clip(RoundedCornerShape(2.dp))
                .background(accent)
        )
        Spacer(Modifier.width(10.dp))

        Column(Modifier.width(46.dp)) {
            if (event.allDay) {
                Text(
                    text = stringResource(R.string.day_items_all),
                    style = MaterialTheme.typography.labelLarge,
                    color = Eink.Black,
                )
                Text(
                    text = stringResource(R.string.day_items_day),
                    style = MaterialTheme.typography.labelSmall,
                    color = Eink.Graphite,
                )
            } else {
                Text(
                    text = resolveDateTime(event.startMillis, false, zone).toLocalTime().format(clock),
                    style = MaterialTheme.typography.labelLarge,
                    color = Eink.Black,
                )
                Text(
                    text = resolveDateTime(event.endMillis, false, zone).toLocalTime().format(clock),
                    style = MaterialTheme.typography.labelSmall,
                    color = Eink.Graphite,
                )
            }
        }
        Spacer(Modifier.width(8.dp))

        val purpose = row.link.eventLabel()
        Column(Modifier.weight(1f)) {
            Text(
                text = event.title.ifBlank { stringResource(R.string.common_untitled) },
                style = MaterialTheme.typography.bodyLarge,
                color = Eink.Black,
                maxLines = if (purpose == null) 2 else 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (purpose != null) {
                Text(
                    text = purpose,
                    style = MaterialTheme.typography.bodySmall,
                    color = Eink.Graphite,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

/** Un recordatorio del día: su marca para completarlo, el título y la lista. */
@Composable
private fun TaskRow(row: TaskWithList, modifier: Modifier = Modifier, onToggle: (Boolean) -> Unit, onClick: () -> Unit) {
    val task = row.task
    val completed = task.completedAt != null

    Row(
        modifier
            .fillMaxWidth()
            .einkClickable(onClick = onClick)
            .padding(start = 6.dp, end = 14.dp, top = 2.dp, bottom = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        EinkRadioCheck(checked = completed, onCheckedChange = onToggle)
        PlannerBadge(row)
        Spacer(Modifier.width(4.dp))
        Column(Modifier.weight(1f)) {
            Text(
                text = row.planner.text.ifBlank { stringResource(R.string.common_untitled) },
                style = MaterialTheme.typography.bodyLarge,
                fontWeight = FontWeight.SemiBold,
                color = if (completed) Eink.Slate else Eink.Black,
                textDecoration = if (completed) TextDecoration.LineThrough else null,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = listOfNotNull(row.link.taskLabel(), row.listName).joinToString("  ·  "),
                style = MaterialTheme.typography.bodySmall,
                color = Eink.Slate,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        // El punto lleva el color de la lista de Google a la que pertenece.
        Box(
            Modifier
                .size(6.dp)
                .clip(RoundedCornerShape(3.dp))
                .background(EinkPalette.forArgb(row.listColorArgb))
        )
    }
}

/** Una nota del día: miniatura, título (o primera línea transcrita, o la hora) y hora. */
@Composable
private fun NoteRow(note: InkNoteEntity, zone: ZoneId, modifier: Modifier = Modifier, onClick: () -> Unit) {
    val document = remember(note.id, note.updatedAt) { StrokeCodec.decode(note.strokesJson) }
    val time = Instant.ofEpochMilli(note.updatedAt).atZone(zone).toLocalTime().format(clock)
    val title = note.title?.takeIf { it.isNotBlank() }
        ?: note.recognizedFlat?.lineSequence()?.map { it.trim() }?.firstOrNull { it.isNotEmpty() }
        ?: stringResource(R.string.note_at_time, time)

    Row(
        modifier
            .fillMaxWidth()
            .einkClickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        InkPreview(
            document = document,
            modifier = Modifier
                .size(width = 56.dp, height = 36.dp)
                .clip(RoundedCornerShape(5.dp))
                .border(HairlineWidth, Eink.Hairline, RoundedCornerShape(5.dp))
                .padding(2.dp),
        )
        Spacer(Modifier.width(10.dp))
        Column(Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.bodyLarge,
                color = Eink.Black,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = time,
                style = MaterialTheme.typography.bodySmall,
                color = Eink.Slate,
            )
        }
    }
}
