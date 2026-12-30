package com.weto.booxcal.ui.planner

import com.weto.booxcal.domain.planner.link
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.weto.booxcal.R
import com.weto.booxcal.data.local.dao.TaskWithList
import com.weto.booxcal.domain.planner.PlannerMark
import com.weto.booxcal.domain.planner.PlannerTag
import com.weto.booxcal.domain.planner.nextFreeNumber
import com.weto.booxcal.domain.planner.planner
import com.weto.booxcal.ui.theme.ControlCorner
import com.weto.booxcal.ui.theme.Eink
import com.weto.booxcal.ui.theme.EinkButton
import com.weto.booxcal.ui.theme.EinkDatePickerDialog
import com.weto.booxcal.ui.theme.EinkDialog
import com.weto.booxcal.ui.theme.EinkHint
import com.weto.booxcal.ui.theme.EinkRadioCheck
import com.weto.booxcal.ui.theme.HairlineWidth
import com.weto.booxcal.ui.theme.einkClickable
import com.weto.booxcal.util.MILLIS_PER_DAY
import com.weto.booxcal.util.rememberLocale
import java.time.LocalDate
import java.time.format.DateTimeFormatter

@Composable
fun markName(mark: PlannerMark): String = stringResource(
    when (mark) {
        PlannerMark.NONE -> R.string.planner_mark_none
        PlannerMark.IN_PROGRESS -> R.string.planner_mark_in_progress
        PlannerMark.FORWARDED -> R.string.planner_mark_forwarded
        PlannerMark.DELEGATED -> R.string.planner_mark_delegated
        PlannerMark.CANCELLED -> R.string.planner_mark_cancelled
    }
)

/**
 * La prioridad y la marca de una tarea, al lado de su círculo. Al tocarla se
 * cambian. La A1 va en negro: es la que hay que encontrar de un vistazo.
 */
@Composable
fun PlannerBadge(row: TaskWithList, modifier: Modifier = Modifier) {
    var open by remember(row.task.id) { mutableStateOf(false) }
    val tag = row.planner.tag
    val done = row.task.completedAt != null
    // Hecha, la única marca que sigue diciendo algo es que se canceló.
    val mark = tag.mark.takeIf { it != PlannerMark.NONE && (!done || it == PlannerMark.CANCELLED) }
    val top = tag.letter == 'A' && tag.number == 1 && !done
    val ink = when {
        top -> Eink.White
        done -> Eink.Slate
        else -> Eink.Black
    }

    Row(
        modifier
            .clip(ControlCorner)
            .einkClickable { open = true }
            .padding(horizontal = 4.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            Modifier
                .defaultMinSize(minWidth = 34.dp, minHeight = 26.dp)
                .clip(ControlCorner)
                .background(if (top) Eink.Black else Eink.White)
                .border(HairlineWidth, if (tag.letter == null) Eink.Hairline else ink, ControlCorner),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = tag.label.ifEmpty { "–" },
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.Bold,
                color = if (tag.letter == null) Eink.Slate else ink,
                maxLines = 1,
            )
        }
        if (mark != null) {
            Text(
                text = mark.symbol.toString(),
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                color = if (done) Eink.Slate else Eink.Black,
                maxLines = 1,
                modifier = Modifier.padding(start = 4.dp),
            )
        }
    }

    if (open) PlannerDialog(row, onDismiss = { open = false })
}

/** Letra, número y marca. La usan la ventana de prioridad y el editor. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun PlannerChoices(
    tag: PlannerTag,
    nextNumber: (Char) -> Int,
    onChange: (PlannerTag) -> Unit,
    /** Pasada a otro día no se elige aquí: se elige el día. */
    marks: List<PlannerMark> = PlannerMark.entries - PlannerMark.FORWARDED,
) {
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            PlannerTag.LETTERS.forEach { letter ->
                EinkButton(
                    label = letter.toString(),
                    onClick = { if (tag.letter != letter) onChange(tag.copy(letter = letter, number = nextNumber(letter))) },
                    selected = tag.letter == letter,
                    minWidth = 56.dp,
                )
            }
            EinkButton(
                label = stringResource(R.string.planner_no_priority),
                onClick = { onChange(tag.copy(letter = null, number = null)) },
                selected = tag.letter == null,
            )
        }
        EinkHint(
            stringResource(
                when (tag.letter) {
                    'A' -> R.string.planner_hint_a
                    'B' -> R.string.planner_hint_b
                    'C' -> R.string.planner_hint_c
                    else -> R.string.planner_hint_none
                }
            )
        )
        if (tag.letter != null) {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                (1..PlannerTag.MAX_NUMBER).forEach { number ->
                    EinkButton(
                        label = number.toString(),
                        onClick = { onChange(tag.copy(number = number)) },
                        selected = tag.number == number,
                        minWidth = 40.dp,
                    )
                }
            }
        }
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            marks.forEach { mark ->
                EinkButton(
                    label = if (mark == PlannerMark.NONE) markName(mark) else "${mark.symbol} ${markName(mark)}",
                    onClick = { onChange(tag.copy(mark = mark)) },
                    selected = tag.mark == mark,
                )
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun PlannerDialog(
    row: TaskWithList,
    onDismiss: () -> Unit,
    viewModel: PlannerViewModel = viewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val today = LocalDate.now()
    val original = row.planner
    var tag by remember { mutableStateOf(original.tag) }
    var moveTo by remember { mutableStateOf<LocalDate?>(null) }
    var pickingDay by remember { mutableStateOf(false) }

    val dueDay = row.task.dueDayMillis?.let { LocalDate.ofEpochDay(Math.floorDiv(it, MILLIS_PER_DAY)) }

    /** Volver a tocar el mismo día lo deshace. Solo es «pasada» si se retrasa. */
    fun move(date: LocalDate) {
        val undo = moveTo == date
        moveTo = date.takeUnless { undo }
        tag = tag.copy(
            mark = when {
                !undo && dueDay != null && date > dueDay -> PlannerMark.FORWARDED
                tag.mark == PlannerMark.FORWARDED || undo -> original.tag.mark
                tag.mark == PlannerMark.CANCELLED -> PlannerMark.NONE
                else -> tag.mark
            }
        )
    }

    EinkDialog(
        onDismiss = onDismiss,
        title = original.text.ifBlank { stringResource(R.string.common_untitled) },
        modifier = Modifier.width(420.dp),
    ) {
        Column(
            Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            PlannerChoices(
                tag = tag,
                nextNumber = { letter ->
                    nextFreeNumber(letter, state.tasks, row.task.dueDayMillis, exceptId = row.task.id)
                },
                onChange = {
                    // Elegir otra marca deshace el cambio de día sin guardar.
                    if (it.mark != tag.mark) moveTo = null
                    tag = it
                },
            )
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (dueDay != today) {
                    EinkButton(
                        label = "→ " + stringResource(R.string.common_today),
                        onClick = { move(today) },
                        selected = moveTo == today,
                    )
                }
                EinkButton(
                    label = "→ " + stringResource(R.string.planner_move_tomorrow),
                    onClick = { move(today.plusDays(1)) },
                    selected = moveTo == today.plusDays(1),
                )
                val other = moveTo?.takeIf { it != today && it != today.plusDays(1) }
                EinkButton(
                    label = "→ " + (other?.let { shortDay(it) } ?: stringResource(R.string.planner_move_other)),
                    onClick = { pickingDay = true },
                    selected = other != null,
                )
            }
            if (tag.mark == PlannerMark.CANCELLED) EinkHint(stringResource(R.string.planner_cancel_hint))
        }
        Spacer(Modifier.height(12.dp))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            EinkButton(stringResource(R.string.common_cancel), onDismiss, Modifier.weight(1f))
            EinkButton(
                label = stringResource(R.string.common_save),
                onClick = {
                    if (tag != original.tag || moveTo != null) viewModel.apply(row.task.id, tag, moveTo)
                    onDismiss()
                },
                modifier = Modifier.weight(1f),
                emphasized = true,
            )
        }
    }

    if (pickingDay) {
        EinkDatePickerDialog(
            initial = moveTo ?: today.plusDays(1),
            weekStart = state.weekStart,
            onDismiss = { pickingDay = false },
            onSelected = { date ->
                if (date != moveTo) move(date)
                pickingDay = false
            },
        )
    }
}

/** «mié 30»: suficiente dentro de una semana. */
@Composable
internal fun shortDay(date: LocalDate): String {
    val locale = rememberLocale()
    return date.format(DateTimeFormatter.ofPattern("EEE d", locale)).replace(".", "")
}

/** Fila corta de tarea para la matriz y la brújula. */
@Composable
internal fun PlannerRow(
    row: TaskWithList,
    onToggle: (Boolean) -> Unit,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    /** El rol o la piedra debajo del título; sobra donde ya lo dice el grupo. */
    showLink: Boolean = true,
) {
    val done = row.task.completedAt != null
    Row(
        modifier.fillMaxWidth().einkClickable(onClick = onClick).padding(end = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        EinkRadioCheck(checked = done, onCheckedChange = onToggle)
        PlannerBadge(row)
        Column(Modifier.weight(1f).padding(horizontal = 4.dp)) {
            Text(
                text = row.planner.text.ifBlank { stringResource(R.string.common_untitled) },
                style = MaterialTheme.typography.bodyLarge,
                color = if (done) Eink.Slate else Eink.Black,
                textDecoration = if (done) TextDecoration.LineThrough else null,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            row.link.taskLabel()?.takeIf { showLink }?.let {
                Text(it, style = MaterialTheme.typography.labelMedium, color = Eink.Graphite, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
        row.task.dueDayMillis?.let {
            Text(
                text = shortDay(LocalDate.ofEpochDay(Math.floorDiv(it, MILLIS_PER_DAY))),
                style = MaterialTheme.typography.labelMedium,
                color = Eink.Graphite,
                maxLines = 1,
            )
        }
    }
}
