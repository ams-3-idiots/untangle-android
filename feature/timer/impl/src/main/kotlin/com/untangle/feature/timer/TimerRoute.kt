package com.untangle.feature.timer

import androidx.activity.compose.BackHandler
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.platform.LocalContext
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.untangle.core.ui.component.resolve
import com.untangle.feature.timer.presentation.TimerContract
import com.untangle.feature.timer.presentation.TimerScreen
import com.untangle.feature.timer.presentation.TimerViewModel
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

@Composable
fun TimerRoute(
    taskId: String,
    onBack: () -> Unit,
    onShowSnackbar: suspend (String, String?) -> Boolean,
) {
    val viewModel: TimerViewModel = hiltViewModel()
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current

    LaunchedEffect(taskId) { viewModel.handleIntent(TimerContract.Intent.Enter(taskId)) }

    LaunchedEffect(viewModel) {
        // 연달아 껐다 켜면 앞 안내를 거두고 새 것을 띄운다 — 줄을 세우면 지금 상태와 다른 문구가 뒤늦게 뜬다.
        var snackbar: Job? = null
        viewModel.sideEffect.collect { effect ->
            when (effect) {
                TimerContract.SideEffect.NavigateBack -> onBack()
                is TimerContract.SideEffect.ShowSnackbar -> {
                    snackbar?.cancel()
                    snackbar = launch { onShowSnackbar(effect.message.resolve(context), null) }
                }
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
