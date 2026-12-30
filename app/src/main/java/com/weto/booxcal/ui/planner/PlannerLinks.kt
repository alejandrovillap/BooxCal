package com.weto.booxcal.ui.planner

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
import com.weto.booxcal.ui.theme.EinkTile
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

/** La semana en la portada: la misión y las piedras que faltan. Al tocarla, la brújula. */
@Composable
fun WeekStrip(
    mission: String,
    week: WeekCompass,
    onOpenCompass: () -> Unit,
    onOpenMission: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val rocks = week.rocks
    val pending = rocks.filterNot { it.done }
    EinkCard(modifier.fillMaxWidth()) {
        Row(
            Modifier.fillMaxWidth().einkClickable(onClick = onOpenCompass).padding(horizontal = 12.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            EinkTile(Glyph.Compass, Accent.Reminder, size = 34.dp, glyphSize = 20.dp)
            Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
                if (mission.isNotBlank()) {
                    Text(
                        text = mission.replace('\n', ' '),
                        style = MaterialTheme.typography.bodySmall,
                        color = Eink.Graphite,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.fillMaxWidth().einkClickable(onClick = onOpenMission).padding(vertical = 3.dp),
                    )
                }
                val names = pending.map { rock ->
                    val day = rock.row.task.dueDayMillis?.let { shortDay(LocalDate.ofEpochDay(Math.floorDiv(it, MILLIS_PER_DAY))) }
                    rock.row.planner.text.ifBlank { stringResource(R.string.common_untitled) } + day?.let { " ($it)" }.orEmpty()
                }
                Text(
                    text = when {
                        rocks.isEmpty() && week.waiting.isNotEmpty() -> stringResource(R.string.strip_waiting, week.waiting.size)
                        rocks.isEmpty() -> stringResource(R.string.strip_none)
                        pending.isEmpty() -> stringResource(R.string.strip_all_done)
                        else -> "◆ " + names.joinToString("  ◆ ")
                    },
                    style = MaterialTheme.typography.bodyLarge,
                    fontWeight = FontWeight.SemiBold,
                    color = Eink.Black,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            if (rocks.isNotEmpty()) {
                Text(
                    text = "${rocks.size - pending.size}/${rocks.size}",
                    style = MaterialTheme.typography.titleMedium,
                    color = Eink.Black,
                    modifier = Modifier.padding(end = 8.dp),
                )
            }
            EinkGlyph(Glyph.ChevronRight, size = 18.dp, tint = Eink.Black)
        }
    }
}
