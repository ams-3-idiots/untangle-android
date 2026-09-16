package com.untangle.feature.timer.presentation

import androidx.annotation.StringRes
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.untangle.core.designsystem.component.UntangleButton
import com.untangle.core.designsystem.component.UntangleButtonRole
import com.untangle.core.designsystem.component.UntangleCheckbox
import com.untangle.core.designsystem.theme.UntangleTheme
import com.untangle.core.ui.component.UntangleScreenHeader
import com.untangle.feature.timer.R
import com.untangle.feature.timer.domain.model.TimerPhase
import com.untangle.feature.timer.notification.formatRemaining

// TODO(#405): 준비·진행·완료·휴식 화면은 이 파일을 통째로 대체한다 — 지금은 상태 전이를 눈으로
//  확인하는 최소 배선이다.
@Composable
internal fun TimerScreen(
    taskId: String,
    onBack: () -> Unit,
    viewModel: TimerViewModel = hiltViewModel(),
) {
    val context = LocalContext.current
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val onIntent = viewModel::handleIntent

    LaunchedEffect(taskId) { viewModel.handleIntent(TimerContract.Intent.Enter(taskId)) }
    LaunchedEffect(viewModel) {
        viewModel.sideEffect.collect { effect ->
            when (effect) {
                TimerContract.SideEffect.NavigateBack -> onBack()
            }
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(UntangleTheme.colors.background.basic)
            .statusBarsPadding(),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(UntangleTheme.dimens.space4),
    ) {
        UntangleScreenHeader(
            title = stringResource(R.string.timer_screen_title),
            onBack = onBack,
        )
        // 할 일을 아직 못 읽은 구간에는 제목도 남은 시간도 댈 수 없다.
        if (state.isLoading) return@Column

        Text(
            text = state.title,
            style = UntangleTheme.typography.title3,
            color = UntangleTheme.colors.label.strong,
        )
        Text(
            text = formatRemaining(context, state.remainingMillis),
            style = UntangleTheme.typography.display1,
            color = UntangleTheme.colors.label.strong,
        )

        state.orderedSubtasks.forEach { subtask ->
            Row(
                horizontalArrangement = Arrangement.spacedBy(UntangleTheme.dimens.space2),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                UntangleCheckbox(
                    checked = subtask.isDone,
                    onToggle = { onIntent(TimerContract.Intent.ToggleSubtask(subtask.id)) },
                )
                Text(
                    text = subtask.title,
                    style = UntangleTheme.typography.body2,
                    color = UntangleTheme.colors.label.normal,
                )
            }
        }

        when (state.phase) {
            TimerPhase.READY -> Action(R.string.timer_start_button, TimerContract.Intent.Start, onIntent)

            TimerPhase.RUNNING -> {
                Action(R.string.timer_stop_button, TimerContract.Intent.Pause, onIntent)
                Action(R.string.timer_reset_button, TimerContract.Intent.BackToReady, onIntent, secondary = true)
            }

            TimerPhase.PAUSED -> {
                Action(R.string.timer_resume_button, TimerContract.Intent.Resume, onIntent)
                Action(R.string.timer_reset_button, TimerContract.Intent.BackToReady, onIntent, secondary = true)
            }

            TimerPhase.FINISHED -> {
                Action(R.string.timer_complete_button, TimerContract.Intent.CompleteTask, onIntent)
                Action(R.string.timer_break_button, TimerContract.Intent.StartBreak, onIntent, secondary = true)
                Action(R.string.timer_extend_button, TimerContract.Intent.BackToReady, onIntent, secondary = true)
                Action(R.string.timer_finish_button, TimerContract.Intent.EndSession, onIntent, secondary = true)
            }

            TimerPhase.BREAK -> Action(R.string.timer_break_end_button, TimerContract.Intent.BackToReady, onIntent)
        }
    }
}

@Composable
private fun Action(
    @StringRes textRes: Int,
    intent: TimerContract.Intent,
    onIntent: (TimerContract.Intent) -> Unit,
    secondary: Boolean = false,
) {
    UntangleButton(
        text = stringResource(textRes),
        onClick = { onIntent(intent) },
        role = if (secondary) UntangleButtonRole.Secondary else UntangleButtonRole.Primary,
    )
}
