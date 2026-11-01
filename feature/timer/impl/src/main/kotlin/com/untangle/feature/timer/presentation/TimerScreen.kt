package com.untangle.feature.timer.presentation

import android.view.WindowManager
import androidx.activity.compose.LocalActivity
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.untangle.core.common.time.toWallClockTime
import com.untangle.core.designsystem.component.UntangleDialog
import com.untangle.core.designsystem.theme.UntangleTheme
import com.untangle.feature.timer.R
import com.untangle.feature.timer.domain.model.TimerMode
import com.untangle.feature.timer.domain.model.TimerPhase
import com.untangle.feature.timer.domain.model.TimerSession
import com.untangle.feature.timer.domain.model.remainingMillis
import com.untangle.feature.timer.presentation.component.TimerActionButton
import com.untangle.feature.timer.presentation.component.TimerControls
import com.untangle.feature.timer.presentation.component.TimerFinishedContent
import com.untangle.feature.timer.presentation.component.TimerMinuteWheel
import com.untangle.feature.timer.presentation.component.TimerRing
import com.untangle.feature.timer.presentation.component.TimerRingCenter
import com.untangle.feature.timer.presentation.component.TimerSubtaskList
import com.untangle.feature.timer.presentation.component.TimerTopBar
import com.untangle.feature.timer.util.formatClock
import kotlinx.coroutines.delay
import java.time.Instant
import java.time.LocalTime

private val ControlsHeight = 72.dp
private val PillButtonWidth = 160.dp
private val PillButtonHeight = 56.dp
private val BreakButtonBorder = 1.5.dp

@Composable
internal fun TimerScreen(
    state: TimerContract.State,
    onIntent: (TimerContract.Intent) -> Unit,
) {
    if (state.isExitDialogVisible) {
        UntangleDialog(
            title = stringResource(R.string.timer_exit_dialog_title),
            onConfirm = { onIntent(TimerContract.Intent.EndSession) },
            onDismissRequest = { onIntent(TimerContract.Intent.DismissExitDialog) },
            text = stringResource(R.string.timer_exit_dialog_body),
            confirmLabel = stringResource(R.string.timer_exit_button),
            dismissLabel = stringResource(R.string.timer_dialog_keep_button),
        )
    }

    if (state.isKeepScreenOn && state.isKeepScreenOnToggleVisible) {
        // 뷰의 keepScreenOn(`Modifier.keepScreenOn()` 포함)은 앱을 내렸다 올리면 창 플래그로 굳어 해제되지 않는다(S21 실측).
        val window = LocalActivity.current?.window
        DisposableEffect(window) {
            window?.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
            onDispose { window?.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON) }
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(UntangleTheme.colors.background.gray)
            .statusBarsPadding()
            .navigationBarsPadding(),
    ) {
        TimerTopBar(
            isFinished = state.phase == TimerPhase.FINISHED,
            isCompleteVisible = state.isCompleteChipVisible,
            mode = state.mode.takeIf { state.isModePickerVisible },
            isKeepScreenOn = state.isKeepScreenOn.takeIf { state.isKeepScreenOnToggleVisible },
            onClose = { onIntent(TimerContract.Intent.EndSession) },
            onComplete = { onIntent(TimerContract.Intent.CompleteTask) },
            onPickMode = { onIntent(TimerContract.Intent.PickMode(it)) },
            onToggleKeepScreenOn = { onIntent(TimerContract.Intent.ToggleKeepScreenOn) },
        )
        // 할 일을 아직 못 읽은 구간에는 제목도 남은 시간도 댈 수 없다.
        if (state.isLoading) return@Column

        if (state.phase == TimerPhase.FINISHED) {
            TimerFinishedContent(
                plannedMinutes = ((state.session?.plannedMillis ?: 0L) / MILLIS_PER_MINUTE).toInt(),
                title = state.title,
                onComplete = { onIntent(TimerContract.Intent.CompleteTask) },
                onExtend = { onIntent(TimerContract.Intent.BackToReady) },
                onBreak = { onIntent(TimerContract.Intent.StartBreak) },
                onFinish = { onIntent(TimerContract.Intent.EndSession) },
                modifier = Modifier.weight(1f),
            )
        } else {
            SessionContent(state = state, onIntent = onIntent)
        }
    }
}

@Composable
private fun ColumnScope.SessionContent(
    state: TimerContract.State,
    onIntent: (TimerContract.Intent) -> Unit,
) {
    var wheelRequested by remember { mutableStateOf(false) }
    // 휠이 열린 채 스톱워치로 바꾸면 고를 것이 없어진다 — 준비를 벗어날 때와 같이 닫는다.
    val wheelOpen = wheelRequested && state.isDurationEditable
    val session = state.session

    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier
            .weight(1f)
            .fillMaxWidth()
            .padding(horizontal = UntangleTheme.dimens.gutter),
    ) {
        Spacer(Modifier.height(UntangleTheme.dimens.space8))
        Text(
            text = if (state.phase == TimerPhase.BREAK) {
                stringResource(R.string.timer_break_title)
            } else {
                state.title
            },
            style = UntangleTheme.typography.title2,
            color = UntangleTheme.colors.label.strong,
            textAlign = TextAlign.Center,
        )
        Spacer(Modifier.height(UntangleTheme.dimens.space1))
        Text(
            text = if (state.mode == TimerMode.STOPWATCH) {
                stringResource(R.string.timer_stopwatch_ready_subtitle)
            } else {
                readySubtitle(state.durationMinutes)
            },
            style = UntangleTheme.typography.caption2,
            color = UntangleTheme.colors.label.secondary,
            textAlign = TextAlign.Center,
            minLines = 1,
            maxLines = 1,
            modifier = if (state.phase == TimerPhase.READY) Modifier else Modifier.alpha(0f).clearAndSetSemantics {},
        )

        Spacer(Modifier.height(UntangleTheme.dimens.space4))
        TimerRing(progress = state.elapsedFraction, color = ringColor(state.phase)) {
            if (wheelOpen) {
                TimerMinuteWheel(
                    minutes = state.durationMinutes,
                    onSelect = { onIntent(TimerContract.Intent.PickDuration(it)) },
                    unitLabel = stringResource(R.string.timer_minute_unit),
                    modifier = Modifier.align(Alignment.Center),
                )
            } else {
                TimerRingCenter(
                    remainingText = formatClock(LocalContext.current, state.displaySeconds),
                    modifier = Modifier.align(Alignment.Center),
                    onClick = if (state.isDurationEditable) ({ wheelRequested = true }) else null,
                    endsAtLabel = if (state.isEndsAtLabelVisible && session != null) {
                        runningEndsAtLabel(session, state.nowElapsed)
                    } else {
                        null
                    },
                    pausedLabel = if (state.isPausedLabelVisible) {
                        stringResource(R.string.timer_paused_label)
                    } else {
                        null
                    },
                )
            }
        }

        Spacer(Modifier.height(UntangleTheme.dimens.space5))
        Box(
            modifier = Modifier.fillMaxWidth().height(ControlsHeight),
            contentAlignment = Alignment.Center,
        ) {
            when (state.phase) {
                TimerPhase.READY -> TimerActionButton(
                    text = stringResource(
                        if (wheelOpen) R.string.timer_done_button else R.string.timer_start_button,
                    ),
                    onClick = {
                        if (wheelOpen) {
                            wheelRequested = false
                        } else {
                            onIntent(TimerContract.Intent.Start)
                        }
                    },
                    background = UntangleTheme.colors.primary.strong,
                    contentColor = UntangleTheme.colors.staticWhite,
                    textStyle = UntangleTheme.typography.button1,
                    shape = UntangleTheme.shapes.pill,
                    modifier = Modifier.size(width = PillButtonWidth, height = PillButtonHeight),
                )

                TimerPhase.RUNNING, TimerPhase.PAUSED -> {
                    val paused = state.phase == TimerPhase.PAUSED
                    var confirmingReset by remember { mutableStateOf(false) }
                    TimerControls(
                        paused = paused,
                        onToggle = {
                            onIntent(
                                if (paused) TimerContract.Intent.Resume else TimerContract.Intent.Pause,
                            )
                        },
                        // 흐른 시간이 얼마든 묻는다 — 1분 미만이라 남지 않는다는 사실도 눌러 보기 전에 알려야 한다.
                        onReset = { confirmingReset = true },
                        toggleLabel = stringResource(
                            if (paused) R.string.timer_resume_button else R.string.timer_stop_button,
                        ),
                        resetLabel = stringResource(R.string.timer_reset_button),
                    )
                    if (confirmingReset) {
                        UntangleDialog(
                            title = stringResource(R.string.timer_reset_dialog_title),
                            onConfirm = {
                                confirmingReset = false
                                onIntent(TimerContract.Intent.BackToReady)
                            },
                            onDismissRequest = { confirmingReset = false },
                            text = stringResource(R.string.timer_reset_dialog_body),
                            confirmLabel = stringResource(R.string.timer_reset_button),
                            dismissLabel = stringResource(R.string.timer_dialog_keep_button),
                        )
                    }
                }

                TimerPhase.BREAK -> TimerActionButton(
                    text = stringResource(R.string.timer_break_end_button),
                    onClick = { onIntent(TimerContract.Intent.BackToReady) },
                    background = UntangleTheme.colors.background.basic,
                    contentColor = UntangleTheme.colors.label.normal,
                    textStyle = UntangleTheme.typography.button1,
                    shape = UntangleTheme.shapes.pill,
                    border = BorderStroke(BreakButtonBorder, UntangleTheme.colors.label.assistive),
                    modifier = Modifier.size(width = PillButtonWidth, height = PillButtonHeight),
                )

                TimerPhase.FINISHED -> Unit
            }
        }

        if (state.isSubtasksVisible) {
            Spacer(Modifier.height(UntangleTheme.dimens.space7))
            TimerSubtaskList(
                header = stringResource(R.string.timer_subtask_header),
                count = stringResource(
                    R.string.timer_subtask_count_format,
                    state.orderedSubtasks.count { it.isDone },
                    state.orderedSubtasks.size,
                ),
                subtasks = state.orderedSubtasks,
                onToggle = { onIntent(TimerContract.Intent.ToggleSubtask(it)) },
                modifier = Modifier.weight(1f),
            )
        }
    }
}

@Composable
private fun ringColor(phase: TimerPhase): Color = when (phase) {
    // 준비는 경과가 0이라 호가 보이지 않는다. 완료는 링을 그리지 않는다.
    TimerPhase.READY, TimerPhase.RUNNING, TimerPhase.FINISHED -> UntangleTheme.colors.primary.strong
    TimerPhase.PAUSED -> UntangleTheme.colors.primary.light
    TimerPhase.BREAK -> UntangleTheme.colors.priorityLow.strong
}

@Composable
private fun readySubtitle(durationMinutes: Int): String {
    // 준비 상태에는 세션 틱이 없어 '지금'을 밀어 줄 것이 이 틱뿐이다 — 화면을 열어 두고
    // 한참 뒤에 시작하면 끝 시각이 그만큼 틀린다.
    var now by remember { mutableStateOf(Instant.now()) }
    LaunchedEffect(Unit) {
        while (true) {
            delay(MILLIS_PER_MINUTE)
            now = Instant.now()
        }
    }
    val endsAt = now.plusMillis(durationMinutes * MILLIS_PER_MINUTE).toWallClockTime()
    return stringResource(R.string.timer_ready_subtitle, wallClockLabel(endsAt))
}

@Composable
private fun runningEndsAtLabel(session: TimerSession, nowElapsed: Long): String {
    // 끝 시각은 남은 시간에서 낸다 — 정한 시간을 시작 시각에 더하면 정지로 밀린 만큼 어긋난다.
    // 키가 재개할 때만 바뀌므로 진행 중에는 값이 흔들리지 않는다.
    val endsAt = remember(session.anchorElapsed, session.pausedAtElapsed) {
        Instant.now().plusMillis(session.remainingMillis(nowElapsed)).toWallClockTime()
    }
    return wallClockLabel(endsAt)
}

@Composable
private fun wallClockLabel(time: LocalTime): String = com.untangle.core.ui.component.clockLabel(time)
