package com.untangle.feature.notice

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.untangle.core.deeplink.Source
import com.untangle.feature.notice.presentation.list.NoticeListContract
import com.untangle.feature.notice.presentation.list.NoticeListScreen
import com.untangle.feature.notice.presentation.list.NoticeListViewModel

@Composable
fun NoticeRoute(
    source: Source.Push?,
    onBack: () -> Unit,
) {
    val viewModel: NoticeListViewModel = hiltViewModel()
    val state by viewModel.uiState.collectAsStateWithLifecycle()

    LaunchedEffect(source) { source?.let(viewModel::onExternalRequest) }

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
