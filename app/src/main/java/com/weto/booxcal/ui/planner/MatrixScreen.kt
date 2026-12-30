package com.weto.booxcal.ui.planner

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.weto.booxcal.R
import com.weto.booxcal.data.local.dao.TaskWithList
import com.weto.booxcal.domain.planner.buildMatrix
import com.weto.booxcal.ink.EinkRefresh
import com.weto.booxcal.ui.theme.Eink
import com.weto.booxcal.ui.theme.EinkCard
import com.weto.booxcal.ui.theme.EinkDivider
import com.weto.booxcal.ui.theme.EinkHint
import com.weto.booxcal.ui.theme.EinkIconButton
import com.weto.booxcal.ui.theme.Glyph
import java.time.LocalDate

/** La matriz de Covey con lo pendiente. No se rellena a mano: sale de la prioridad y la fecha. */
@Composable
fun MatrixScreen(
    onOpenTask: (Long) -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    viewModel: PlannerViewModel = viewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val today = LocalDate.now()
    val matrix = remember(state.tasks, today) { buildMatrix(state.tasks, today) }
    val view = LocalView.current
    LaunchedEffect(Unit) { EinkRefresh.fullRefresh(view) }

    @Composable
    fun quadrant(title: Int, hint: Int, rows: List<TaskWithList>, cell: Modifier) = TaskCard(
        title = stringResource(title),
        hint = stringResource(hint),
        rows = rows,
        onToggle = viewModel::toggle,
        onOpen = onOpenTask,
        modifier = cell,
    )

    Column(modifier.fillMaxSize().background(Eink.White)) {
        PlannerTopBar(stringResource(R.string.matrix_title), onBack)
        EinkHint(stringResource(R.string.matrix_hint), Modifier.padding(horizontal = 14.dp, vertical = 6.dp))

        Column(
            Modifier.weight(1f).fillMaxWidth().padding(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(Modifier.weight(1f), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                quadrant(R.string.matrix_q1, R.string.matrix_q1_hint, matrix.doNow, Modifier.weight(1f).fillMaxHeight())
                quadrant(R.string.matrix_q2, R.string.matrix_q2_hint, matrix.plan, Modifier.weight(1f).fillMaxHeight())
            }
            Row(Modifier.weight(1f), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                quadrant(R.string.matrix_q3, R.string.matrix_q3_hint, matrix.delegate, Modifier.weight(1f).fillMaxHeight())
                quadrant(R.string.matrix_q4, R.string.matrix_q4_hint, matrix.drop, Modifier.weight(1f).fillMaxHeight())
            }
            if (matrix.unsorted.isNotEmpty()) {
                quadrant(
                    R.string.matrix_unsorted, R.string.matrix_unsorted_hint, matrix.unsorted,
                    Modifier.weight(0.7f).fillMaxWidth(),
                )
            }
        }
    }
}

@Composable
internal fun PlannerTopBar(title: String, onBack: () -> Unit, actions: @Composable () -> Unit = {}) {
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        EinkIconButton(Glyph.ChevronLeft, onBack, contentDescription = stringResource(R.string.common_back))
        Text(
            text = title,
            style = MaterialTheme.typography.headlineSmall,
            color = Eink.Black,
            maxLines = 1,
            modifier = Modifier.weight(1f).padding(start = 6.dp),
        )
        actions()
    }
    EinkDivider(color = Eink.Black)
}

@Composable
private fun TaskCard(
    title: String,
    hint: String,
    rows: List<TaskWithList>,
    onToggle: (Long, Boolean) -> Unit,
    onOpen: (Long) -> Unit,
    modifier: Modifier,
) {
    EinkCard(modifier) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp)) {
            Text(
                text = "$title (${rows.size})",
                style = MaterialTheme.typography.titleMedium,
                color = Eink.Black,
                maxLines = 1,
            )
            Text(hint, style = MaterialTheme.typography.bodySmall, color = Eink.Graphite, maxLines = 1)
        }
        EinkDivider(color = Eink.Border)
        Box(Modifier.weight(1f).fillMaxWidth()) {
            LazyColumn(Modifier.fillMaxSize()) {
                items(rows, key = { it.task.id }) { row ->
                    PlannerRow(row, onToggle = { onToggle(row.task.id, it) }, onClick = { onOpen(row.task.id) })
                    EinkDivider(color = Eink.Border)
                }
            }
        }
    }
}
