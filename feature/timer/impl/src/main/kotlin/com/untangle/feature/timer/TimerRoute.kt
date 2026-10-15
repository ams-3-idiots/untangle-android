package com.untangle.feature.timer

import androidx.activity.compose.BackHandler
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation3.runtime.EntryProviderScope
import androidx.navigation3.runtime.NavKey
import com.untangle.feature.timer.presentation.TimerContract
import com.untangle.feature.timer.presentation.TimerScreen
import com.untangle.feature.timer.presentation.TimerViewModel
import com.untangle.core.navigation.key.TimerRoute as TimerNavKey

@Composable
fun TimerRoute(
    taskId: String,
    onBack: () -> Unit,
) {
    val viewModel: TimerViewModel = hiltViewModel()
    val state by viewModel.uiState.collectAsStateWithLifecycle()

    LaunchedEffect(taskId) { viewModel.handleIntent(TimerContract.Intent.Enter(taskId)) }

    LaunchedEffect(viewModel) {
        viewModel.sideEffect.collect { effect ->
            when (effect) {
                TimerContract.SideEffect.NavigateBack -> onBack()
            }
        }
    }

    // 닫기 버튼과 같은 자리로 모은다 — back이 백스택만 pop하면 세션과 서비스가 화면 없이 남는다.
    BackHandler { viewModel.handleIntent(TimerContract.Intent.RequestExit) }

    TimerScreen(
        state = state,
        onIntent = viewModel::handleIntent,
    )
}

fun EntryProviderScope<NavKey>.timerEntry(
    onBack: () -> Unit,
) {
    entry<TimerNavKey> { TimerRoute(taskId = it.taskId, onBack = onBack) }
}
