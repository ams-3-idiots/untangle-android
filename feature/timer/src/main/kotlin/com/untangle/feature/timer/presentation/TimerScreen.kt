package com.untangle.feature.timer.presentation

import android.os.SystemClock
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.untangle.core.designsystem.component.UntangleButton
import com.untangle.core.designsystem.component.UntangleButtonRole
import com.untangle.core.designsystem.theme.UntangleTheme
import com.untangle.core.ui.component.UntangleScreenHeader
import com.untangle.feature.timer.R
import com.untangle.feature.timer.data.TimerSessionHolder
import com.untangle.feature.timer.data.repository.TimerTaskRepository
import com.untangle.feature.timer.domain.model.TimerSession
import com.untangle.feature.timer.domain.model.isPaused
import com.untangle.feature.timer.domain.model.remainingMillis
import com.untangle.feature.timer.service.ACTION_FINISH
import com.untangle.feature.timer.service.ACTION_PAUSE
import com.untangle.feature.timer.service.ACTION_RESUME
import com.untangle.feature.timer.service.formatRemaining
import com.untangle.feature.timer.service.sendTimerCommand
import com.untangle.feature.timer.service.startTimerSession
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map
import javax.inject.Inject

// TODO(#405): 세션 길이 선택은 준비 화면이 맡는다 — 그때까지 기본 포모 한 벌만 시작한다.
private const val DEFAULT_DURATION_MILLIS = 25L * 60 * 1000

@Composable
internal fun TimerScreen(
    taskId: String,
    onBack: () -> Unit,
    viewModel: TimerScreenViewModel = hiltViewModel(),
) {
    val context = LocalContext.current
    val session by viewModel.session.collectAsStateWithLifecycle()
    val title by remember(taskId) { viewModel.observeTitle(taskId) }
        .collectAsStateWithLifecycle(initialValue = "")

    var nowElapsed by remember { mutableLongStateOf(SystemClock.elapsedRealtime()) }
    LaunchedEffect(Unit) {
        while (true) {
            delay(1_000)
            nowElapsed = SystemClock.elapsedRealtime()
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
        Text(
            text = title,
            style = UntangleTheme.typography.title3,
            color = UntangleTheme.colors.label.strong,
        )
        Text(
            text = formatRemaining(context, session?.remainingMillis(nowElapsed) ?: 0L),
            style = UntangleTheme.typography.display1,
            color = UntangleTheme.colors.label.strong,
        )

        val running = session
        if (running == null) {
            UntangleButton(
                text = stringResource(R.string.timer_start_button),
                onClick = { context.startTimerSession(taskId, DEFAULT_DURATION_MILLIS) },
            )
        } else {
            UntangleButton(
                text = stringResource(
                    if (running.isPaused) R.string.timer_resume_button
                    else R.string.timer_stop_button,
                ),
                onClick = {
                    context.sendTimerCommand(
                        if (running.isPaused) ACTION_RESUME else ACTION_PAUSE,
                    )
                },
            )
            UntangleButton(
                text = stringResource(R.string.timer_finish_button),
                onClick = { context.sendTimerCommand(ACTION_FINISH) },
                role = UntangleButtonRole.Secondary,
            )
        }
    }
}

/** 후속 작업의 MVI ViewModel이 들어올 자리라 `BaseViewModel` 계약을 따르지 않는다. */
@HiltViewModel
internal class TimerScreenViewModel @Inject constructor(
    holder: TimerSessionHolder,
    private val tasks: TimerTaskRepository,
) : ViewModel() {

    val session: StateFlow<TimerSession?> = holder.session

    fun observeTitle(taskId: String): Flow<String> =
        tasks.observeTask(taskId).map { it?.title.orEmpty() }
}
