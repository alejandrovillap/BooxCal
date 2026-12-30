package com.weto.booxcal.ui.planner

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.weto.booxcal.R
import com.weto.booxcal.data.settings.PlannerMission
import com.weto.booxcal.domain.planner.purposeOf
import com.weto.booxcal.ink.EinkRefresh
import com.weto.booxcal.ui.theme.Eink
import com.weto.booxcal.ui.theme.EinkButton
import com.weto.booxcal.ui.theme.EinkCard
import com.weto.booxcal.ui.theme.EinkCardHeader
import com.weto.booxcal.ui.theme.EinkHint
import com.weto.booxcal.ui.theme.EinkTextField

/** Misión, visión, valores y qué lograr en cada rol: de donde salen las piedras de la semana. */
@Composable
fun MissionScreen(
    onOpenCompass: () -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    viewModel: PlannerViewModel = viewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    // Lo que se está escribiendo; null mientras solo se lee.
    var draft by remember { mutableStateOf<PlannerMission?>(null) }
    val view = LocalView.current
    LaunchedEffect(Unit) { EinkRefresh.fullRefresh(view) }

    /** Salir guarda: un texto así no se puede perder por tocar «atrás». */
    fun save() {
        draft?.let(viewModel::setMission)
        draft = null
    }
    BackHandler(enabled = draft != null) { save() }
    // Tampoco por cambiar de app a mitad de una frase.
    LifecycleEventEffect(Lifecycle.Event.ON_PAUSE) { draft?.let(viewModel::setMission) }

    Column(modifier.fillMaxSize().background(Eink.White).imePadding()) {
        PlannerTopBar(stringResource(R.string.mission_title), onBack = { save(); onBack() }) {
            if (draft != null) {
                EinkButton(stringResource(R.string.common_cancel), { draft = null })
                EinkButton(stringResource(R.string.common_save), { save() }, emphasized = true)
            } else {
                EinkButton(stringResource(R.string.compass_title), onOpenCompass)
                EinkButton(stringResource(R.string.common_edit), { draft = state.mission }, enabled = state.loaded, emphasized = true)
            }
        }
        if (!state.loaded) return@Column

        Column(
            Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 12.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            val editing = draft
            if (editing != null) {
                MissionEditor(editing, state.roles) { draft = it }
            } else if (state.mission.isEmpty) {
                EinkHint(stringResource(R.string.mission_empty), Modifier.padding(8.dp))
                EinkButton(stringResource(R.string.mission_start), { draft = state.mission }, emphasized = true)
            } else {
                MissionReader(state.mission, state.roles)
            }
            Spacer(Modifier.height(16.dp))
        }
    }
}

@Composable
private fun MissionReader(mission: PlannerMission, roles: List<String>) {
    Section(stringResource(R.string.mission_mission)) { Reading(mission.mission) }
    Section(stringResource(R.string.mission_vision)) { Reading(mission.vision) }
    Section(stringResource(R.string.mission_values)) { Reading(mission.valueList.joinToString("\n") { "•  $it" }) }
    if (roles.isNotEmpty()) {
        Section(stringResource(R.string.compass_my_roles)) {
            roles.forEach { role ->
                Column(Modifier.fillMaxWidth()) {
                    Text(role, style = MaterialTheme.typography.titleMedium, color = Eink.Black)
                    EinkHint(purposeOf(mission.purposes, role) ?: stringResource(R.string.mission_unwritten))
                }
            }
        }
    }
}

@Composable
private fun Reading(text: String) {
    if (text.isBlank()) EinkHint(stringResource(R.string.mission_unwritten))
    else Text(text, style = MaterialTheme.typography.titleLarge, color = Eink.Black)
}

@Composable
private fun MissionEditor(mission: PlannerMission, roles: List<String>, onChange: (PlannerMission) -> Unit) {
    Section(stringResource(R.string.mission_mission)) {
        EinkHint(stringResource(R.string.mission_mission_hint))
        LongField(mission.mission, 5) { onChange(mission.copy(mission = it)) }
    }
    Section(stringResource(R.string.mission_vision)) {
        EinkHint(stringResource(R.string.mission_vision_hint))
        LongField(mission.vision, 5) { onChange(mission.copy(vision = it)) }
    }
    Section(stringResource(R.string.mission_values)) {
        EinkHint(stringResource(R.string.mission_values_hint))
        LongField(mission.values, 5) { onChange(mission.copy(values = it)) }
    }
    Section(stringResource(R.string.compass_my_roles)) {
        EinkHint(stringResource(if (roles.isEmpty()) R.string.mission_no_roles else R.string.mission_roles_hint))
        roles.forEach { role ->
            EinkTextField(
                value = mission.purposes[role].orEmpty(),
                onValueChange = { onChange(mission.copy(purposes = mission.purposes + (role to it))) },
                label = role,
                placeholder = stringResource(R.string.mission_purpose_placeholder),
                singleLine = false,
            )
        }
    }
    EinkHint(stringResource(R.string.mission_local_hint))
}

@Composable
private fun LongField(value: String, lines: Int, onChange: (String) -> Unit) {
    EinkTextField(value = value, onValueChange = onChange, singleLine = false, minLines = lines)
}

@Composable
private fun Section(title: String, content: @Composable ColumnScope.() -> Unit) {
    EinkCard(Modifier.fillMaxWidth()) {
        EinkCardHeader(title)
        Column(
            Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
            content = content,
        )
    }
}
