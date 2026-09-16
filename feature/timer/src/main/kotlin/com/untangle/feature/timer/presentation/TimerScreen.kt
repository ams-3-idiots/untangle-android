package com.untangle.feature.timer.presentation

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.untangle.core.common.time.toWallClockTime
import com.untangle.core.designsystem.component.UntangleIconCircle
import com.untangle.core.designsystem.component.pressScaleClickable
import com.untangle.core.designsystem.icon.UntangleIcons
import com.untangle.core.designsystem.theme.UntangleTheme
import com.untangle.feature.timer.R
import com.untangle.feature.timer.domain.model.TimerPhase
import com.untangle.feature.timer.presentation.component.TimerControls
import com.untangle.feature.timer.presentation.component.TimerMinuteWheel
import com.untangle.feature.timer.presentation.component.TimerRing
import com.untangle.feature.timer.presentation.component.TimerSubtaskList
import com.untangle.feature.timer.notification.formatRemaining
import kotlinx.coroutines.delay
import java.time.Instant
import java.time.LocalTime

private val ScreenGutter = 24.dp
private val TopBarGutter = 20.dp
private val TopBarTop = 16.dp
private val CloseButtonSize = 44.dp
private val CloseIconSize = 20.dp
private val CompleteChipWidth = 64.dp
private val CompleteChipHeight = 40.dp
private val TitleGap = 17.dp
private val SubtitleGap = 2.dp
private val RingGap = 16.dp
private val PausedLabelGap = 4.dp
private val ControlsGap = 30.dp
private val SubtaskGap = 34.dp
private val PillButtonWidth = 160.dp
private val PillButtonHeight = 56.dp
private val BreakButtonBorder = 1.5.dp
private val HaloSize = 160.dp
private val HaloIconSize = 72.dp

/** Figma 상단 174dp에서 닫기 버튼 줄(위 여백 + 버튼)을 뺀 값 — 두 값이 바뀌면 함께 바뀐다. */
private val HaloGap = 174.dp - TopBarTop - CloseButtonSize

private val PrimaryActionHeight = 54.dp
private val SecondaryActionHeight = 52.dp
private val TextActionHeight = 48.dp
private val ActionGap = 12.dp

/** 48sp Medium에 맞는 타이포 슬롯이 없어 display1에서 파생한다 — 패밀리·자간은 물려받는다. */
private val remainingTimeStyle: TextStyle
    @Composable get() = UntangleTheme.typography.display1.copy(
        fontWeight = FontWeight.Medium,
        fontSize = 48.sp,
        lineHeight = 58.sp,
    )

@Composable
internal fun TimerScreen(
    taskId: String,
    onBack: () -> Unit,
    viewModel: TimerViewModel = hiltViewModel(),
) {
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
            .background(UntangleTheme.colors.background.gray)
            .statusBarsPadding()
            .navigationBarsPadding(),
    ) {
        TimerTopBar(state = state, onIntent = onIntent)
        // 할 일을 아직 못 읽은 구간에는 제목도 남은 시간도 댈 수 없다.
        if (state.loading) return@Column

        if (state.phase == TimerPhase.FINISHED) {
            FinishedContent(state = state, onIntent = onIntent)
        } else {
            SessionContent(state = state, onIntent = onIntent)
        }
    }
}

@Composable
private fun TimerTopBar(
    state: TimerContract.State,
    onIntent: (TimerContract.Intent) -> Unit,
) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = TopBarGutter, end = TopBarGutter, top = TopBarTop),
    ) {
        // 어느 상태에서든 세션을 버리고 닫는다.
        UntangleIconCircle(
            modifier = Modifier.pressScaleClickable(
                onClick = { onIntent(TimerContract.Intent.EndSession) },
            ),
            backgroundColor = UntangleTheme.colors.background.basic,
            contentColor = UntangleTheme.colors.label.strong,
            size = CloseButtonSize,
        ) {
            Icon(
                imageVector = UntangleIcons.X,
                contentDescription = stringResource(R.string.timer_cd_close),
                modifier = Modifier.size(CloseIconSize),
            )
        }
        if (state.phase == TimerPhase.FINISHED) {
            Text(
                text = stringResource(R.string.timer_finished_label),
                style = UntangleTheme.typography.caption1,
                color = UntangleTheme.colors.label.neutral,
                modifier = Modifier.align(Alignment.Center),
            )
        }
        if (state.showCompleteChip) {
            TimerActionButton(
                text = stringResource(R.string.timer_task_complete_button),
                onClick = { onIntent(TimerContract.Intent.CompleteTask) },
                background = UntangleTheme.colors.background.lightViolet,
                contentColor = UntangleTheme.colors.primary.strong,
                textStyle = UntangleTheme.typography.subtitle2,
                shape = UntangleTheme.shapes.pill,
                modifier = Modifier
                    .align(Alignment.CenterEnd)
                    .size(width = CompleteChipWidth, height = CompleteChipHeight),
            )
        }
    }
}

@Composable
private fun ColumnScope.SessionContent(
    state: TimerContract.State,
    onIntent: (TimerContract.Intent) -> Unit,
) {
    var wheelRequested by remember { mutableStateOf(false) }
    val wheelOpen = wheelRequested && state.phase == TimerPhase.READY

    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier
            .weight(1f)
            .fillMaxWidth()
            .padding(horizontal = ScreenGutter),
    ) {
        Spacer(Modifier.height(TitleGap))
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
        sessionSubtitle(state)?.let { subtitle ->
            Spacer(Modifier.height(SubtitleGap))
            Text(
                text = subtitle,
                style = UntangleTheme.typography.caption2,
                color = UntangleTheme.colors.label.neutral,
                textAlign = TextAlign.Center,
            )
        }

        Spacer(Modifier.height(RingGap))
        TimerRing(progress = state.elapsedFraction, color = ringColor(state.phase)) {
            RingCenter(
                state = state,
                wheelOpen = wheelOpen,
                onIntent = onIntent,
                onOpenWheel = { wheelRequested = true },
            )
        }

        Spacer(Modifier.height(ControlsGap))
        when (state.phase) {
            TimerPhase.READY -> TimerActionButton(
                text = stringResource(R.string.timer_start_button),
                onClick = {
                    wheelRequested = false
                    onIntent(TimerContract.Intent.Start)
                },
                background = UntangleTheme.colors.primary.strong,
                contentColor = UntangleTheme.colors.staticWhite,
                textStyle = UntangleTheme.typography.button1,
                shape = UntangleTheme.shapes.pill,
                modifier = Modifier.size(width = PillButtonWidth, height = PillButtonHeight),
            )

            TimerPhase.RUNNING, TimerPhase.PAUSED -> {
                val paused = state.phase == TimerPhase.PAUSED
                TimerControls(
                    paused = paused,
                    onToggle = {
                        onIntent(
                            if (paused) TimerContract.Intent.Resume else TimerContract.Intent.Pause,
                        )
                    },
                    onReset = { onIntent(TimerContract.Intent.BackToReady) },
                    toggleLabel = stringResource(
                        if (paused) R.string.timer_resume_button else R.string.timer_stop_button,
                    ),
                    resetLabel = stringResource(R.string.timer_reset_button),
                )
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

            // 완료는 링도 하위 작업도 없는 다른 구성이라 이 함수로 오지 않는다.
            TimerPhase.FINISHED -> Unit
        }

        if (state.showSubtasks) {
            Spacer(Modifier.height(SubtaskGap))
            TimerSubtaskList(
                header = stringResource(R.string.timer_subtask_header),
                count = stringResource(
                    R.string.timer_subtask_count_format,
                    state.subtasks.count { it.isDone },
                    state.subtasks.size,
                ),
                subtasks = state.orderedSubtasks,
                onToggle = { onIntent(TimerContract.Intent.ToggleSubtask(it)) },
                modifier = Modifier.weight(1f),
            )
        }
    }
}

@Composable
private fun BoxScope.RingCenter(
    state: TimerContract.State,
    wheelOpen: Boolean,
    onIntent: (TimerContract.Intent) -> Unit,
    onOpenWheel: () -> Unit,
) {
    if (wheelOpen) {
        TimerMinuteWheel(
            minutes = state.durationMinutes,
            onSelect = { onIntent(TimerContract.Intent.PickDuration(it)) },
            unitLabel = stringResource(R.string.timer_minute_unit),
            modifier = Modifier.align(Alignment.Center),
        )
        return
    }

    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier.align(Alignment.Center),
    ) {
        Text(
            text = formatRemaining(LocalContext.current, state.remainingMillis),
            style = remainingTimeStyle,
            color = UntangleTheme.colors.label.strong,
            modifier = if (state.phase == TimerPhase.READY) {
                Modifier.pressScaleClickable(onClick = onOpenWheel)
            } else {
                Modifier
            },
        )
        if (state.showPausedLabel) {
            Spacer(Modifier.height(PausedLabelGap))
            Text(
                text = stringResource(R.string.timer_paused_label),
                style = UntangleTheme.typography.caption1,
                color = UntangleTheme.colors.label.neutral,
            )
        }
    }
}

@Composable
private fun ColumnScope.FinishedContent(
    state: TimerContract.State,
    onIntent: (TimerContract.Intent) -> Unit,
) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier
            .weight(1f)
            .fillMaxWidth()
            .padding(start = ScreenGutter, end = ScreenGutter, bottom = ScreenGutter),
    ) {
        Spacer(Modifier.height(HaloGap))
        UntangleIconCircle(
            backgroundColor = UntangleTheme.colors.background.lightViolet,
            contentColor = UntangleTheme.colors.primary.strong,
            size = HaloSize,
        ) {
            Icon(
                imageVector = UntangleIcons.Check,
                contentDescription = null,
                modifier = Modifier.size(HaloIconSize),
            )
        }

        Spacer(Modifier.height(UntangleTheme.dimens.space6))
        Text(
            text = stringResource(
                R.string.timer_finished_title,
                ((state.session?.plannedMillis ?: 0L) / MILLIS_PER_MINUTE).toInt(),
            ),
            style = UntangleTheme.typography.title1,
            color = UntangleTheme.colors.label.strong,
            textAlign = TextAlign.Center,
        )
        Spacer(Modifier.height(UntangleTheme.dimens.space2))
        Text(
            text = stringResource(R.string.timer_finished_question, state.title),
            style = UntangleTheme.typography.body2,
            color = UntangleTheme.colors.label.neutral,
            textAlign = TextAlign.Center,
        )

        Spacer(Modifier.weight(1f))
        TimerActionButton(
            text = stringResource(R.string.timer_complete_button),
            onClick = { onIntent(TimerContract.Intent.CompleteTask) },
            background = UntangleTheme.colors.primary.strong,
            contentColor = UntangleTheme.colors.staticWhite,
            textStyle = UntangleTheme.typography.button1,
            modifier = Modifier
                .fillMaxWidth()
                .height(PrimaryActionHeight),
        )
        Spacer(Modifier.height(ActionGap))
        Row(
            horizontalArrangement = Arrangement.spacedBy(ActionGap),
            modifier = Modifier.fillMaxWidth(),
        ) {
            TimerActionButton(
                text = stringResource(R.string.timer_extend_button),
                onClick = { onIntent(TimerContract.Intent.BackToReady) },
                background = UntangleTheme.colors.background.basic,
                contentColor = UntangleTheme.colors.label.neutral,
                textStyle = UntangleTheme.typography.button1,
                border = BorderStroke(
                    UntangleTheme.dimens.hairline,
                    UntangleTheme.colors.label.disable,
                ),
                modifier = Modifier
                    .weight(1f)
                    .height(SecondaryActionHeight),
            )
            TimerActionButton(
                text = stringResource(R.string.timer_break_button),
                onClick = { onIntent(TimerContract.Intent.StartBreak) },
                background = UntangleTheme.colors.background.basic,
                contentColor = UntangleTheme.colors.label.neutral,
                textStyle = UntangleTheme.typography.button1,
                border = BorderStroke(
                    UntangleTheme.dimens.hairline,
                    UntangleTheme.colors.label.disable,
                ),
                modifier = Modifier
                    .weight(1f)
                    .height(SecondaryActionHeight),
            )
        }
        Spacer(Modifier.height(ActionGap))
        TimerActionButton(
            text = stringResource(R.string.timer_finish_button),
            onClick = { onIntent(TimerContract.Intent.EndSession) },
            background = Color.Transparent,
            contentColor = UntangleTheme.colors.label.neutral,
            textStyle = UntangleTheme.typography.label1,
            modifier = Modifier
                .fillMaxWidth()
                .height(TextActionHeight),
        )
    }
}

/** 크기는 호출부가 [modifier]로 준다 — 이 화면의 버튼은 크기가 서로 다르다. */
@Composable
private fun TimerActionButton(
    text: String,
    onClick: () -> Unit,
    background: Color,
    contentColor: Color,
    textStyle: TextStyle,
    modifier: Modifier = Modifier,
    shape: Shape = UntangleTheme.shapes.card,
    border: BorderStroke? = null,
) {
    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .pressScaleClickable(onClick = onClick)
            .clip(shape)
            .background(background)
            .then(if (border == null) Modifier else Modifier.border(border, shape)),
    ) {
        Text(text = text, style = textStyle, color = contentColor)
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
private fun sessionSubtitle(state: TimerContract.State): String? = when (state.phase) {
    TimerPhase.READY -> {
        // 준비 상태에는 세션 틱이 없어 '지금'을 밀어 줄 것이 이 틱뿐이다 — 화면을 열어 두고
        // 한참 뒤에 시작하면 끝 시각이 그만큼 틀린다.
        var now by remember { mutableStateOf(Instant.now()) }
        LaunchedEffect(Unit) {
            while (true) {
                delay(MILLIS_PER_MINUTE)
                now = Instant.now()
            }
        }
        val endsAt = now.plusMillis(state.durationMinutes * MILLIS_PER_MINUTE).toWallClockTime()
        stringResource(R.string.timer_ready_subtitle, wallClockLabel(endsAt))
    }

    TimerPhase.RUNNING, TimerPhase.PAUSED -> {
        val session = state.session
        if (session != null && session.plannedMillis != null) {
            // 끝 시각은 남은 시간에서 낸다 — 정한 시간을 시작 시각에 더하면 정지로 밀린 만큼
            // 어긋난다. 키가 재개할 때만 바뀌므로 진행 중에는 값이 흔들리지 않는다.
            val endsAt = remember(session.endsAtElapsed, session.pausedAtElapsed) {
                Instant.now().plusMillis(state.remainingMillis).toWallClockTime()
            }
            stringResource(
                R.string.timer_session_subtitle,
                wallClockLabel(session.startedAt.toWallClockTime()),
                wallClockLabel(endsAt),
            )
        } else {
            null
        }
    }

    TimerPhase.FINISHED, TimerPhase.BREAK -> null
}

/** 12시간제 시 숫자 — 0시·12시가 둘 다 "12시"라 나머지 연산만으로는 나오지 않는다. */
@Composable
private fun wallClockLabel(time: LocalTime): String = stringResource(
    if (time.hour >= 12) R.string.timer_time_pm else R.string.timer_time_am,
    (time.hour % 12).let { if (it == 0) 12 else it },
    time.minute,
)
