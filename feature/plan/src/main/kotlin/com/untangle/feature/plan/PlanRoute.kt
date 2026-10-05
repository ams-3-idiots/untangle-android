package com.untangle.feature.plan

import androidx.activity.ComponentActivity
import androidx.activity.compose.LocalActivity
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation3.runtime.EntryProviderScope
import androidx.navigation3.runtime.NavKey
import com.untangle.core.ui.component.resolve
import com.untangle.feature.plan.presentation.PlanContract
import com.untangle.feature.plan.presentation.PlanScreen
import com.untangle.feature.plan.presentation.PlanViewModel
import com.untangle.core.navigation.PlanRoute as PlanNavKey

/**
 * [editSheet]는 열린 할 일이 없을 때도 늘 호출된다(`todoId == null`이면 닫힘). 닫힌 뒤 도착하는
 * 스낵바 SideEffect를 슬롯 쪽 호스트가 받으려면 늘 컴포지션에 있어야 하기 때문이다.
 */
@Composable
fun PlanRoute(
    onShowSnackbar: suspend (String, String?) -> Boolean,
    editSheet: @Composable (todoId: String?, onDismiss: () -> Unit) -> Unit,
) {
    val activity = checkNotNull(LocalActivity.current as? ComponentActivity)
    // 탭 전환이 이 entry를 pop하므로 entry 범위 owner면 탭 왕복마다 VM이 새로 만들어진다 — Activity 범위로 둔다.
    val viewModel = hiltViewModel<PlanViewModel>(viewModelStoreOwner = activity)
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current
    var openTodoId by rememberSaveable { mutableStateOf<String?>(null) }

    LifecycleResumeEffect(viewModel) {
        viewModel.handleIntent(PlanContract.Intent.Resumed)
        onPauseOrDispose {}
    }

    LaunchedEffect(viewModel) {
        viewModel.sideEffect.collect { effect ->
            when (effect) {
                is PlanContract.SideEffect.ShowMessage -> onShowSnackbar(effect.message.resolve(context), null)
            }
        }
    }

    PlanScreen(
        state = state,
        onIntent = viewModel::handleIntent,
        onOpenTask = { openTodoId = it },
    )
    editSheet(openTodoId) { openTodoId = null }
}

fun EntryProviderScope<NavKey>.planEntry(
    onShowSnackbar: suspend (String, String?) -> Boolean,
    editSheet: @Composable (todoId: String?, onDismiss: () -> Unit) -> Unit,
) {
    entry<PlanNavKey> { PlanRoute(onShowSnackbar = onShowSnackbar, editSheet = editSheet) }
}
