package com.untangle.feature.settings

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation3.runtime.EntryProviderScope
import androidx.navigation3.runtime.NavKey
import com.untangle.feature.settings.presentation.privacy.PrivacyContract
import com.untangle.feature.settings.presentation.privacy.PrivacyScreen
import com.untangle.feature.settings.presentation.privacy.PrivacyViewModel
import com.untangle.core.navigation.PrivacyRoute as PrivacyNavKey

/**
 * Public entry point for the 개인정보 처리 screen (everything else is `internal`). Stateful host;
 * back navigation is hoisted to the app-owned host.
 *
 * 스낵바 콜백을 받지 않는다 — 이 화면이 쥔 동작은 기록 스위치 하나이고, 그 쓰기 실패는
 * **의도적으로 무음**이다(스위치가 저장값에 머무는 것으로 드러난다).
 */
@Composable
fun PrivacyRoute(
    onBack: () -> Unit,
) {
    val viewModel: PrivacyViewModel = hiltViewModel()
    val state by viewModel.uiState.collectAsStateWithLifecycle()

    LaunchedEffect(viewModel) {
        viewModel.sideEffect.collect { effect ->
            when (effect) {
                is PrivacyContract.SideEffect.NavigateBack -> onBack()
            }
        }
    }

    PrivacyScreen(
        state = state,
        onIntent = viewModel::handleIntent,
    )
}

/** Registers the 개인정보 처리 destination — a plain back-stack destination(navigation-conventions §A), not an overlay. */
fun EntryProviderScope<NavKey>.privacyEntry(
    onBack: () -> Unit,
) {
    entry<PrivacyNavKey> {
        PrivacyRoute(onBack = onBack)
    }
}
