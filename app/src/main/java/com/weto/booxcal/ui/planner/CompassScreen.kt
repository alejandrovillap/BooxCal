package com.weto.booxcal.ui.planner

import java.time.format.DateTimeFormatter
import java.time.ZoneId
import com.weto.booxcal.ui.theme.EinkGlyph
import com.weto.booxcal.ui.theme.einkClickable
import com.weto.booxcal.util.resolveDateTime
import com.weto.booxcal.util.resolveDate
import com.weto.booxcal.util.MILLIS_PER_DAY
import com.weto.booxcal.domain.planner.purposeOf
import com.weto.booxcal.domain.planner.planner
import com.weto.booxcal.domain.planner.RoleRocks
import com.weto.booxcal.domain.planner.Rock
import com.weto.booxcal.domain.planner.PlannerLink
import com.weto.booxcal.data.local.dao.EventWithCalendar
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.stringArrayResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.weto.booxcal.R
import com.weto.booxcal.data.local.dao.TaskWithList
import com.weto.booxcal.domain.planner.buildCompass
import com.weto.booxcal.ink.EinkRefresh
import com.weto.booxcal.ui.theme.Accent
import com.weto.booxcal.ui.theme.Eink
import com.weto.booxcal.ui.theme.EinkButton
import com.weto.booxcal.ui.theme.EinkCard
import com.weto.booxcal.ui.theme.EinkDialog
import com.weto.booxcal.ui.theme.EinkDivider
import com.weto.booxcal.ui.theme.EinkHint
import com.weto.booxcal.ui.theme.EinkIconButton
import com.weto.booxcal.ui.theme.EinkTextField
import com.weto.booxcal.ui.theme.Glyph
import com.weto.booxcal.util.rememberDateFormat
import com.weto.booxcal.util.startOfWeek
import java.time.LocalDate

/** La brújula semanal: los roles y las piedras grandes de cada uno en la semana. */
@Composable
fun CompassScreen(
    onOpenTask: (Long) -> Unit,
    onOpenEvent: (Long) -> Unit,
    /** Apartar hora en la agenda para una piedra: el día propuesto, la tarea y si con eso se la pasa de día. */
    onSchedule: (LocalDate, TaskWithList, Boolean) -> Unit,
    onOpenMission: () -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    viewModel: PlannerViewModel = viewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val today = LocalDate.now()
    var weekOffset by rememberSaveable { mutableLongStateOf(0L) }
    val week = today.startOfWeek(state.weekStart).plusWeeks(weekOffset)
    val events by remember(week) { viewModel.weekEvents(week) }.collectAsStateWithLifecycle(emptyList())
    val compass = remember(state.tasks, state.roles, week, today, events) {
        buildCompass(state.tasks, state.roles, week, today, events)
    }
    var editingRoles by remember { mutableStateOf(false) }
    var addingTo by remember { mutableStateOf<PlannerLink?>(null) }
    val dayFormat = rememberDateFormat(R.string.pattern_day_month)
    val view = LocalView.current
    LaunchedEffect(Unit) { EinkRefresh.fullRefresh(view) }

    Column(modifier.fillMaxSize().background(Eink.White)) {
        PlannerTopBar(stringResource(R.string.compass_title), onBack) {
            EinkButton(stringResource(R.string.mission_mission), onOpenMission)
            EinkButton(stringResource(R.string.compass_roles), { editingRoles = true })
        }
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center,
        ) {
            EinkIconButton(
                Glyph.ChevronLeft, { weekOffset-- },
                contentDescription = stringResource(R.string.compass_previous_week),
            )
            Text(
                text = "${week.format(dayFormat)} – ${week.plusDays(6).format(dayFormat)}".replace(".", ""),
                style = MaterialTheme.typography.titleLarge,
                color = Eink.Black,
                modifier = Modifier.padding(horizontal = 10.dp),
            )
            EinkIconButton(
                Glyph.ChevronRight, { weekOffset++ },
                contentDescription = stringResource(R.string.compass_next_week),
            )
            if (weekOffset != 0L) {
                EinkButton(stringResource(R.string.section_this_week), { weekOffset = 0 }, Modifier.padding(start = 10.dp))
            }
        }
        if (!state.loaded) return@Column

        LazyColumn(
            Modifier.fillMaxSize().padding(horizontal = 8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            if (state.mission.mission.isNotBlank()) item(key = "mission") {
                Text(
                    text = state.mission.mission,
                    style = MaterialTheme.typography.bodyLarge,
                    color = Eink.Graphite,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.fillMaxWidth().einkClickable(onClick = onOpenMission).padding(horizontal = 8.dp, vertical = 4.dp),
                )
            }
            if (!state.hasList) item { EinkHint(stringResource(R.string.task_no_lists), Modifier.padding(8.dp)) }
            if (compass.roles.isEmpty()) {
                item(key = "empty") {
                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        EinkHint(stringResource(R.string.compass_empty))
                        EinkButton(stringResource(R.string.compass_choose_roles), { editingRoles = true }, emphasized = true)
                    }
                }
            }
            items(compass.roles, key = { "role-${it.role}" }) { group ->
                RoleCard(
                    group = group,
                    purpose = purposeOf(state.mission.purposes, group.role),
                    onToggle = viewModel::toggle,
                    onOpenTask = onOpenTask,
                    onOpenEvent = onOpenEvent,
                    onSchedule = { rock -> onSchedule(scheduleDay(rock.row, today), rock.row, rock.slots.isEmpty()) },
                    onAdd = if (state.hasList) ({ addingTo = it }) else null,
                )
            }
            if (compass.waiting.isNotEmpty()) {
                item(key = "waiting") {
                    EinkCard(Modifier.fillMaxWidth()) {
                        CardTitle(stringResource(R.string.compass_waiting), stringResource(R.string.compass_waiting_hint))
                        compass.waiting.forEach { row ->
                            EinkDivider(color = Eink.Border)
                            PlannerRow(row, onToggle = { viewModel.toggle(row.task.id, it) }, onClick = { onOpenTask(row.task.id) })
                            Row(Modifier.padding(start = INDENT, bottom = 8.dp)) {
                                EinkButton(stringResource(R.string.compass_schedule), { onSchedule(today, row, true) })
                            }
                        }
                    }
                }
            }
            item(key = "end") { Spacer(Modifier.height(16.dp)) }
        }
    }

    if (editingRoles) {
        RolesDialog(state.roles, onDismiss = { editingRoles = false }) {
            viewModel.setRoles(it)
            editingRoles = false
        }
    }
    addingTo?.let { link ->
        // Una piedra tiene toda la semana de plazo; un paso es para hoy.
        val day = if (link.rock == null) week.plusDays(6) else maxOf(week, minOf(today, week.plusDays(6)))
        TaskDialog(link, week, today, day, onDismiss = { addingTo = null }) { title, due ->
            viewModel.addTask(title, link, due)
            addingTo = null
        }
    }
}

/** Para apartar hora se propone el día que ya tiene, si no ha pasado. */
private fun scheduleDay(row: TaskWithList, today: LocalDate): LocalDate =
    row.task.dueDayMillis?.let { LocalDate.ofEpochDay(Math.floorDiv(it, MILLIS_PER_DAY)) }?.takeIf { it > today } ?: today

/** Lo que cuelga de una piedra empieza donde su título, pasado el círculo. */
private val INDENT = 48.dp

private val clock: DateTimeFormatter = DateTimeFormatter.ofPattern("HH:mm")

@Composable
private fun CardTitle(title: String, hint: String?, modifier: Modifier = Modifier) {
    Column(modifier.padding(horizontal = 14.dp, vertical = 10.dp)) {
        Text(
            text = title,
            style = MaterialTheme.typography.titleLarge,
            color = Eink.Black,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        if (hint != null) EinkHint(hint)
    }
}

/** Un rol en la semana: su propósito, sus piedras con lo que cuelga de ellas y el resto. */
@Composable
private fun RoleCard(
    group: RoleRocks,
    purpose: String?,
    onToggle: (Long, Boolean) -> Unit,
    onOpenTask: (Long) -> Unit,
    onOpenEvent: (Long) -> Unit,
    onSchedule: (Rock) -> Unit,
    onAdd: ((PlannerLink) -> Unit)?,
) {
    @Composable
    fun taskRow(row: TaskWithList, modifier: Modifier = Modifier, showLink: Boolean = false) =
        PlannerRow(row, { onToggle(row.task.id, it) }, { onOpenTask(row.task.id) }, modifier, showLink)

    EinkCard(Modifier.fillMaxWidth()) {
        Row(Modifier.fillMaxWidth().padding(end = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            CardTitle(group.role, purpose, Modifier.weight(1f))
            if (group.rocks.isNotEmpty()) EinkHint("${group.rocks.count { it.done }}/${group.rocks.size}")
            if (onAdd != null) {
                EinkIconButton(
                    Glyph.Plus, { onAdd(PlannerLink(group.role)) },
                    contentDescription = stringResource(R.string.compass_new_rock),
                    accent = Accent.Reminder,
                )
            }
        }
        group.rocks.forEach { rock ->
            EinkDivider(color = Eink.Border)
            taskRow(rock.row)
            rock.slots.forEach { EventLine(it, Modifier.padding(start = INDENT)) { onOpenEvent(it.event.id) } }
            rock.steps.forEach { taskRow(it, Modifier.padding(start = INDENT)) }
            if (!rock.done) {
                Row(Modifier.padding(start = INDENT, bottom = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    EinkButton(stringResource(R.string.compass_schedule), { onSchedule(rock) })
                    if (onAdd != null) {
                        EinkButton(
                            stringResource(R.string.compass_add_step),
                            { onAdd(PlannerLink(group.role, rock.row.planner.text)) },
                        )
                    }
                }
            }
        }
        if (group.events.isNotEmpty() || group.tasks.isNotEmpty()) {
            EinkDivider(color = Eink.Border)
            EinkHint(stringResource(R.string.compass_other), Modifier.padding(start = 14.dp, top = 8.dp))
            group.events.forEach { EventLine(it, Modifier.padding(start = 14.dp)) { onOpenEvent(it.event.id) } }
            group.tasks.forEach { taskRow(it, showLink = true) }
        }
    }
}

/** Un rato de la agenda: día, hora y título. */
@Composable
private fun EventLine(row: EventWithCalendar, modifier: Modifier = Modifier, onClick: () -> Unit) {
    val zone = ZoneId.systemDefault()
    val event = row.event
    val day = shortDay(resolveDate(event.startMillis, event.allDay, zone))
    val time = if (event.allDay) "" else " · " + resolveDateTime(event.startMillis, false, zone).toLocalTime().format(clock)
    Row(
        modifier.fillMaxWidth().einkClickable(onClick = onClick).padding(horizontal = 4.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        EinkGlyph(Glyph.Clock, size = 18.dp, tint = Eink.Black)
        Text(day + time, style = MaterialTheme.typography.labelLarge, color = Eink.Black, maxLines = 1)
        Text(
            text = event.title.ifBlank { stringResource(R.string.common_untitled) },
            style = MaterialTheme.typography.bodyMedium,
            color = Eink.Graphite,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun TaskDialog(
    link: PlannerLink,
    week: LocalDate,
    today: LocalDate,
    initialDay: LocalDate,
    onDismiss: () -> Unit,
    onSave: (String, LocalDate) -> Unit,
) {
    var title by remember { mutableStateOf("") }
    var due by remember { mutableStateOf(initialDay) }
    val dialogTitle = link.rock?.let { stringResource(R.string.compass_step_for, it) }
        ?: stringResource(R.string.compass_rock_for, link.role.orEmpty())

    EinkDialog(onDismiss, dialogTitle, Modifier.width(420.dp)) {
        EinkTextField(
            value = title,
            onValueChange = { title = it },
            placeholder = stringResource(if (link.rock == null) R.string.compass_rock_placeholder else R.string.compass_step_placeholder),
        )
        Spacer(Modifier.height(10.dp))
        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            (0L..6L).map(week::plusDays).forEach { day ->
                EinkButton(shortDay(day), { due = day }, selected = due == day, enabled = day >= today)
            }
        }
        Spacer(Modifier.height(12.dp))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            EinkButton(stringResource(R.string.common_cancel), onDismiss, Modifier.weight(1f))
            EinkButton(
                stringResource(R.string.common_save), { onSave(title, due) }, Modifier.weight(1f),
                enabled = title.isNotBlank(), emphasized = true,
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun RolesDialog(initial: List<String>, onDismiss: () -> Unit, onSave: (List<String>) -> Unit) {
    var roles by remember { mutableStateOf(initial) }
    var draft by remember { mutableStateOf("") }
    val suggestions = stringArrayResource(R.array.compass_role_suggestions)
        .filter { name -> roles.none { it.equals(name, ignoreCase = true) } }

    fun withRole(name: String): List<String> {
        val clean = name.trim()
        return if (clean.isEmpty() || roles.any { it.equals(clean, ignoreCase = true) }) roles else roles + clean
    }

    EinkDialog(onDismiss, stringResource(R.string.compass_my_roles), Modifier.width(420.dp)) {
        Column(
            Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            EinkHint(stringResource(R.string.compass_roles_hint))
            roles.forEach { role ->
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        role,
                        style = MaterialTheme.typography.bodyLarge,
                        color = Eink.Black,
                        modifier = Modifier.weight(1f),
                    )
                    EinkButton(stringResource(R.string.common_remove), { roles = roles - role })
                }
            }
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                EinkTextField(
                    value = draft,
                    onValueChange = { draft = it },
                    placeholder = stringResource(R.string.compass_role_placeholder),
                    modifier = Modifier.weight(1f),
                )
                EinkButton(
                    stringResource(R.string.common_add),
                    { roles = withRole(draft); draft = "" },
                    enabled = draft.isNotBlank(),
                )
            }
            if (suggestions.isNotEmpty()) {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    suggestions.forEach { name -> EinkButton("+ $name", { roles = withRole(name) }) }
                }
            }
        }
        Spacer(Modifier.height(12.dp))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            EinkButton(stringResource(R.string.common_cancel), onDismiss, Modifier.weight(1f))
            // Lo escrito sin pulsar «Añadir» también cuenta.
            EinkButton(stringResource(R.string.common_save), { onSave(withRole(draft)) }, Modifier.weight(1f), emphasized = true)
        }
    }
}
