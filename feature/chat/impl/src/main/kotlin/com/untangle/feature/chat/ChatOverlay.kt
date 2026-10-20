package com.untangle.feature.chat

import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.testTagsAsResourceId
import androidx.compose.ui.unit.dp
import com.untangle.core.designsystem.component.UntangleBottomSheet
import com.untangle.core.navigation.Navigator
import com.untangle.core.navigation.request.newRequestId
import com.untangle.core.ui.LocalAnalyticsHelper
import com.untangle.core.ui.TrackPageJank
import com.untangle.feature.chat.api.ChatNavKey
import com.untangle.feature.plan.api.PlanNavKey
import com.untangle.feature.plan.api.PlanRequest
import com.untangle.feature.todo.api.TodoNavKey
import kotlinx.coroutines.launch

/** 오버레이를 닫거나 다른 탭으로 가는 것은 시트가 내려간 뒤다. */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalComposeUiApi::class)
@Composable
fun ChatOverlay(navigator: Navigator) {
    val chat = navigator.state.overlay as? ChatNavKey ?: return
    val analytics = LocalAnalyticsHelper.current
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val scope = rememberCoroutineScope()
    val hideThen: (() -> Unit) -> Unit = { action ->
        scope.launch { sheetState.hide() }.invokeOnCompletion { action() }
    }
    UntangleBottomSheet(
        onDismissRequest = navigator::dismissOverlay,
        modifier = Modifier
            .semantics { testTagsAsResourceId = true }
            .testTag(CHAT_SHEET_TEST_TAG),
        sheetState = sheetState,
        contentPadding = PaddingValues(0.dp),
        showDragHandle = false,
    ) {
        TrackPageJank(pageName = chat::class.simpleName ?: "ChatNavKey")
        ChatSheet(
            itemId = chat.itemId,
            splitIntro = chat.splitIntro,
            onDismiss = { hideThen { if (!sheetState.isVisible) navigator.dismissOverlay() } },
            onOpened = {
                analytics.logEvent(
                    "chat_opened",
                    mapOf("source" to chat.source, "onboarding" to false),
                )
            },
            onNavigateToPlanDay = { date -> hideThen { navigator.navigateToPlanDay(date) } },
            onNavigateToTodo = { hideThen(navigator::navigateToTodo) },
        )
    }
}

/**
 * :baselineprofile은 com.android.test 모듈이라 프로젝트 모듈에 의존할 수 없어
 * `BaselineProfileGenerator.kt`가 이 문자열을 하드코딩으로 복제한다 — 리네임 시 동반 수정.
 */
private const val CHAT_SHEET_TEST_TAG = "chat_sheet"

private fun Navigator.navigateToPlanDay(date: String) = navigate(PlanNavKey(PlanRequest.ShowDay(date, newRequestId())))

private fun Navigator.navigateToTodo() = navigate(TodoNavKey)
