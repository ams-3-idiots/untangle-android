package com.untangle.feature.notice

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation3.runtime.EntryProviderScope
import androidx.navigation3.runtime.NavKey
import com.untangle.feature.notice.presentation.list.NoticeListContract
import com.untangle.feature.notice.presentation.list.NoticeListScreen
import com.untangle.feature.notice.presentation.list.NoticeListViewModel
import com.untangle.core.navigation.key.NoticeRoute as NoticeNavKey

@Composable
fun NoticeRoute(
    onBack: () -> Unit,
) {
    val viewModel: NoticeListViewModel = hiltViewModel()
    val state by viewModel.uiState.collectAsStateWithLifecycle()

    LaunchedEffect(viewModel) {
        viewModel.sideEffect.collect { effect ->
            when (effect) {
                NoticeListContract.SideEffect.NavigateBack -> onBack()
            }
        }
    }

    NoticeListScreen(
        state = state,
        onIntent = viewModel::handleIntent,
    )
}

fun EntryProviderScope<NavKey>.noticeEntry(
    onBack: () -> Unit,
) {
    entry<NoticeNavKey> {
        NoticeRoute(onBack = onBack)
    }
}
