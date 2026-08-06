package com.untangle.feature.todo

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.platform.LocalContext
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation3.runtime.EntryProviderScope
import androidx.navigation3.runtime.NavKey
import com.untangle.core.ui.component.resolve
import com.untangle.feature.todo.presentation.archive.ArchiveContract
import com.untangle.feature.todo.presentation.archive.ArchiveScreen
import com.untangle.feature.todo.presentation.archive.ArchiveViewModel
import com.untangle.core.navigation.ArchiveRoute as ArchiveNavKey

/**
 * 보관함 페이지 public 진입점(백스택 목적지 — 홈 햄버거에서 진입). 상태 수집·SideEffect 배선 후
 * stateless [ArchiveScreen]을 렌더하며, 네비게이션·스낵바는 hoist.
 */
@Composable
fun ArchiveRoute(
    onNavigate: (NavKey) -> Unit,
    onShowSnackbar: suspend (String, String?) -> Boolean,
) {
    val viewModel: ArchiveViewModel = hiltViewModel()
    val state by viewModel.uiState.collectAsStateWithLifecycle()

    val context = LocalContext.current

    LaunchedEffect(viewModel) {
        viewModel.sideEffect.collect { effect ->
            when (effect) {
                is ArchiveContract.SideEffect.Navigate -> onNavigate(effect.key)
                is ArchiveContract.SideEffect.ShowMessage ->
                    onShowSnackbar(effect.message.resolve(context), null)
            }
        }
    }

    ArchiveScreen(
        state = state,
        onIntent = viewModel::handleIntent,
    )
}

/** app entry provider에 보관함 목적지를 등록한다. */
fun EntryProviderScope<NavKey>.archiveEntry(
    onNavigate: (NavKey) -> Unit,
    onShowSnackbar: suspend (String, String?) -> Boolean,
) {
    entry<ArchiveNavKey> {
        ArchiveRoute(onNavigate = onNavigate, onShowSnackbar = onShowSnackbar)
    }
}
