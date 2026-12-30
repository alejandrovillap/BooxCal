package com.weto.booxcal.ui.planner

import com.weto.booxcal.ui.theme.EinkRadioCheck
import com.weto.booxcal.ui.theme.EinkDivider
import com.weto.booxcal.domain.planner.link
import com.weto.booxcal.domain.planner.Rock
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.weto.booxcal.R
import com.weto.booxcal.data.settings.AppSettings
import com.weto.booxcal.data.local.dao.TaskWithList
import com.weto.booxcal.domain.planner.PlannerContext
import com.weto.booxcal.domain.planner.PlannerLink
import com.weto.booxcal.domain.planner.WeekCompass
import com.weto.booxcal.domain.planner.planner
import com.weto.booxcal.ui.theme.Accent
import com.weto.booxcal.ui.theme.Eink
import com.weto.booxcal.ui.theme.EinkButton
import com.weto.booxcal.ui.theme.EinkCard
import com.weto.booxcal.ui.theme.EinkGlyph
import com.weto.booxcal.ui.theme.EinkHint
import com.weto.booxcal.ui.theme.Glyph
import com.weto.booxcal.ui.theme.einkClickable
import com.weto.booxcal.util.MILLIS_PER_DAY
import java.time.LocalDate

fun AppSettings.plannerContext(tasks: List<TaskWithList>) =
    PlannerContext(roles = plannerRoles, purposes = mission.purposes, weekStart = weekStart, tasks = tasks)

/** «◆ Familia» en una piedra grande, «◇ Terminar la propuesta» en uno de sus pasos. */
fun PlannerLink.taskLabel(): String? = rock?.let { "◇ $it" } ?: role?.let { "◆ $it" }

/** En un evento, la piedra a la que se le apartó el rato o, si no hay, el rol. */
fun PlannerLink.eventLabel(): String? = rock?.let { "◇ $it" } ?: role

/** Rol y, si ese rol tiene piedras en la semana, a cuál sirve. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun LinkChoices(
    link: PlannerLink,
    context: PlannerContext,
    day: LocalDate?,
    isTask: Boolean,
    onChange: (PlannerLink) -> Unit,
    exceptId: Long? = null,
) {
    val rocks = context.rocksFor(link, day, LocalDate.now(), exceptId)
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            EinkButton(
                stringResource(R.string.compass_no_role),
                { onChange(PlannerLink.EMPTY) },
                selected = link.role == null,
            )
            context.rolesWith(link.role).forEach { role ->
                val selected = role.equals(link.role, ignoreCase = true)
                EinkButton(role, { if (!selected) onChange(PlannerLink(role)) }, selected = selected)
            }
        }
        if (link.role != null && rocks.isNotEmpty()) {
            EinkHint(stringResource(R.string.link_serves))
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                EinkButton(
                    stringResource(if (isTask) R.string.link_is_rock else R.string.link_only_role),
                    { onChange(link.copy(rock = null)) },
                    selected = link.rock == null,
                )
                rocks.forEach { rock ->
                    EinkButton("◇ $rock", { onChange(link.copy(rock = rock)) }, selected = rock.equals(link.rock, ignoreCase = true))
                }
            }
        }
        EinkHint(
            stringResource(
                when {
                    link.role == null -> R.string.link_hint_none
                    link.rock != null -> R.string.link_hint_step
                    isTask -> R.string.compass_role_hint
                    else -> R.string.link_hint_event_role
                }
            )
        )
    }
}

/**
 * Las piedras grandes de la semana en la portada: cada una con su sitio, para
 * que se lea entera. El título lleva a la brújula; cada piedra, a su detalle.
 */
@Composable
fun WeekRocksCard(
    mission: String,
    week: WeekCompass,
    onOpenCompass: () -> Unit,
    onOpenMission: () -> Unit,
    onOpenRock: (Long) -> Unit,
    onToggleRock: (Long, Boolean) -> Unit,
    modifier: Modifier = Modifier,
) {
    val rocks = week.rocks.sortedBy { it.done }
    EinkCard(modifier.fillMaxWidth()) {
        Row(
            Modifier.fillMaxWidth().einkClickable(onClick = onOpenCompass).padding(start = 14.dp, end = 12.dp, top = 8.dp, bottom = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = stringResource(R.string.standby_rocks),
                style = MaterialTheme.typography.titleMedium,
                color = Eink.Black,
                maxLines = 1,
                modifier = Modifier.weight(1f),
            )
            if (rocks.isNotEmpty()) {
                Text(
                    text = "${rocks.count { it.done }}/${rocks.size}",
                    style = MaterialTheme.typography.titleMedium,
                    color = Eink.Black,
                    modifier = Modifier.padding(end = 6.dp),
                )
            }
            EinkGlyph(Glyph.ChevronRight, size = 18.dp, tint = Eink.Black)
        }
        if (mission.isNotBlank()) {
            Text(
                text = mission.replace('\n', ' '),
                style = MaterialTheme.typography.bodyMedium,
                color = Eink.Graphite,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.fillMaxWidth().einkClickable(onClick = onOpenMission).padding(start = 14.dp, end = 14.dp, bottom = 6.dp),
            )
        }
        if (rocks.isEmpty()) {
            Text(
                text = if (week.waiting.isEmpty()) stringResource(R.string.strip_none) else stringResource(R.string.strip_waiting, week.waiting.size),
                style = MaterialTheme.typography.bodyLarge,
                color = Eink.Black,
                modifier = Modifier.fillMaxWidth().einkClickable(onClick = onOpenCompass).padding(start = 14.dp, end = 14.dp, bottom = 12.dp),
            )
            return@EinkCard
        }
        BoxWithConstraints(Modifier.fillMaxWidth()) {
            val columns = (maxWidth / ROCK_MIN_WIDTH).toInt().coerceIn(1, ROCK_COLUMNS).coerceAtMost(rocks.size)
            val room = columns * ROCK_LINES
            // Lo que no cabe se cuenta en el último hueco, que lleva a la brújula.
            val shown = if (rocks.size > room) rocks.take(room - 1) else rocks
            val hidden = rocks.size - shown.size
            val singleLine = rocks.size <= columns
            Column(Modifier.fillMaxWidth()) {
                (if (hidden > 0) shown + null else shown).chunked(columns).forEach { line ->
                    EinkDivider()
                    Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min), verticalAlignment = Alignment.CenterVertically) {
                        line.forEachIndexed { index, rock ->
                            if (index > 0) EinkDivider(vertical = true)
                            if (rock != null) {
                                RockTile(rock, if (singleLine) 2 else 1, { onToggleRock(rock.row.task.id, it) }, { onOpenRock(rock.row.task.id) }, Modifier.weight(1f))
                            } else {
                                Text(
                                    text = stringResource(R.string.standby_more, hidden),
                                    style = MaterialTheme.typography.titleMedium,
                                    color = Eink.Black,
                                    modifier = Modifier.weight(1f).einkClickable(onClick = onOpenCompass).padding(14.dp),
                                )
                            }
                        }
                        repeat(columns - line.size) { Spacer(Modifier.weight(1f)) }
                    }
                }
            }
        }
    }
}

/** Nombre, a qué rol pertenece, para cuándo es y cuántos pasos lleva. */
@Composable
private fun RockTile(rock: Rock, titleLines: Int, onToggle: (Boolean) -> Unit, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val today = LocalDate.now()
    val due = rock.row.task.dueDayMillis?.let { LocalDate.ofEpochDay(Math.floorDiv(it, MILLIS_PER_DAY)) }
    val late = !rock.done && due != null && due < today
    val steps = rock.steps.size.takeIf { it > 0 }
        ?.let { stringResource(R.string.rock_steps, rock.steps.count { step -> step.task.completedAt != null }, it) }
    val day = due?.let { if (it == today) stringResource(R.string.common_today) else shortDay(it) }
    Row(
        modifier.einkClickable(onClick = onClick).padding(end = 10.dp, top = 4.dp, bottom = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        EinkRadioCheck(checked = rock.done, onCheckedChange = onToggle)
        Column(Modifier.weight(1f)) {
            Text(
                text = rock.row.planner.text.ifBlank { stringResource(R.string.common_untitled) },
                style = MaterialTheme.typography.bodyLarge,
                fontWeight = FontWeight.Bold,
                color = if (rock.done) Eink.Slate else Eink.Black,
                textDecoration = if (rock.done) TextDecoration.LineThrough else null,
                maxLines = titleLines,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = listOfNotNull(day, rock.row.link.role, steps).joinToString(" · "),
                style = MaterialTheme.typography.bodyMedium,
                color = if (late) Accent.Today else Eink.Graphite,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

private val ROCK_MIN_WIDTH = 200.dp
private const val ROCK_COLUMNS = 4
private const val ROCK_LINES = 2
