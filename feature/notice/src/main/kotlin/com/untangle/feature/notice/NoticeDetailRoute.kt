package com.untangle.feature.notice

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation3.runtime.EntryProviderScope
import androidx.navigation3.runtime.NavKey
import com.untangle.feature.notice.presentation.detail.NoticeDetailContract
import com.untangle.feature.notice.presentation.detail.NoticeDetailScreen
import com.untangle.feature.notice.presentation.detail.NoticeDetailViewModel
import com.untangle.core.navigation.key.NoticeDetailRoute as NoticeDetailNavKey

@Composable
fun NoticeDetailRoute(
    noticeId: String,
    onBack: () -> Unit,
) {
    val viewModel: NoticeDetailViewModel = hiltViewModel()
    val state by viewModel.uiState.collectAsStateWithLifecycle()

    LaunchedEffect(noticeId) {
        viewModel.handleIntent(NoticeDetailContract.Intent.Enter(noticeId))
    }

    LaunchedEffect(viewModel) {
        viewModel.sideEffect.collect { effect ->
            when (effect) {
                NoticeDetailContract.SideEffect.NavigateBack -> onBack()
            }
        }
    }

    NoticeDetailScreen(
        state = state,
        onIntent = viewModel::handleIntent,
    )
}

fun EntryProviderScope<NavKey>.noticeDetailEntry(
    onBack: () -> Unit,
) {
    entry<NoticeDetailNavKey> { key ->
        NoticeDetailRoute(
            noticeId = key.noticeId,
            onBack = onBack,
        )
    }
}
