package com.untangle.feature.chat

import android.os.Build
import android.view.WindowManager
import androidx.activity.compose.BackHandler
import androidx.activity.compose.LocalActivity
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material3.BottomSheetScaffold
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.SheetValue
import androidx.compose.material3.rememberBottomSheetScaffoldState
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.dismiss
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.testTagsAsResourceId
import androidx.compose.ui.unit.dp
import com.untangle.core.designsystem.theme.UntangleTheme
import com.untangle.core.navigation.Navigator
import com.untangle.core.navigation.request.newRequestId
import com.untangle.core.ui.LocalAnalyticsHelper
import com.untangle.core.ui.TrackPageJank
import com.untangle.feature.chat.api.ChatNavKey
import com.untangle.feature.plan.api.PlanNavKey
import com.untangle.feature.plan.api.PlanRequest
import com.untangle.feature.todo.api.TodoNavKey
import kotlinx.coroutines.flow.dropWhile
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

/** 오버레이를 닫거나 다른 탭으로 가는 것은 시트가 내려간 뒤다. */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalComposeUiApi::class)
@Composable
fun ChatOverlay(navigator: Navigator) {
    val chat = navigator.state.overlay as? ChatNavKey ?: return
    val analytics = LocalAnalyticsHelper.current
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val scope = rememberCoroutineScope()
    val window = checkNotNull(LocalActivity.current).window
    DisposableEffect(window) {
        val previous = window.attributes.softInputMode
        val adjustment = if (Build.VERSION.SDK_INT >= 30) {
            WindowManager.LayoutParams.SOFT_INPUT_ADJUST_NOTHING
        } else {
            @Suppress("DEPRECATION")
            WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE
        }
        // IME 위치는 인셋이 결정하므로 플랫폼의 pan을 함께 적용하지 않는다.
        window.attributes = window.attributes.apply {
            softInputMode = (previous and WindowManager.LayoutParams.SOFT_INPUT_MASK_ADJUST.inv()) or adjustment
        }
        onDispose { window.attributes = window.attributes.apply { softInputMode = previous } }
    }
    val keyboard = LocalSoftwareKeyboardController.current
    val focusManager = LocalFocusManager.current
    val hideThen: (() -> Unit) -> Unit = { action ->
        keyboard?.hide()
        focusManager.clearFocus(force = true)
        scope.launch {
            sheetState.hide()
            if (!sheetState.isVisible) action()
        }
    }
    val dismiss = { hideThen(navigator::dismissOverlay) }
    LaunchedEffect(sheetState) {
        snapshotFlow { sheetState.hasExpandedState }.first { it }
        sheetState.show()
    }
    LaunchedEffect(sheetState) {
        snapshotFlow {
            sheetState.isVisible || sheetState.targetValue != SheetValue.Hidden || sheetState.isAnimationRunning
        }.dropWhile { !it }.first { !it }
        keyboard?.hide()
        focusManager.clearFocus(force = true)
        navigator.dismissOverlay()
    }
    BackHandler(onBack = dismiss)
    val scrimAlpha by animateFloatAsState(
        targetValue = if (sheetState.targetValue == SheetValue.Hidden) 0f else 1f,
        label = "chatScrim",
    )
    val scrimColor = UntangleTheme.colors.scrim
    val closeLabel = stringResource(R.string.chat_cd_close)
    val paneLabel = stringResource(R.string.chat_sheet_cd_title)
    val focusRequester = remember { FocusRequester() }
    LaunchedEffect(focusRequester) { focusRequester.requestFocus() }
    Box(
        Modifier
            .fillMaxSize()
            // Back 키는 Compose의 포커스 Exit 이동보다 먼저 닫기로 처리한다.
            .onPreviewKeyEvent { event ->
                if (event.key == Key.Back || event.key == Key.Escape) {
                    if (event.type == KeyEventType.KeyUp && !event.nativeKeyEvent.isCanceled) dismiss()
                    true
                } else {
                    false
                }
            }
            .focusProperties { onExit = { cancelFocusChange() } }
            .focusGroup()
            .focusRequester(focusRequester)
            .focusable(),
    ) {
        Box(
            Modifier
                .fillMaxSize()
                .drawBehind { drawRect(scrimColor, alpha = scrimAlpha) }
                .pointerInput(sheetState) { detectTapGestures { dismiss() } }
                .semantics {
                    contentDescription = closeLabel
                    onClick { dismiss(); true }
                    dismiss { dismiss(); true }
                },
        )
        BottomSheetScaffold(
            modifier = Modifier.windowInsetsPadding(
                WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal + WindowInsetsSides.Bottom),
            ),
            scaffoldState = rememberBottomSheetScaffoldState(bottomSheetState = sheetState),
            sheetPeekHeight = 0.dp,
            sheetShape = UntangleTheme.shapes.sheet,
            sheetContainerColor = UntangleTheme.colors.background.basic,
            sheetContentColor = UntangleTheme.colors.label.strong,
            sheetShadowElevation = 0.dp,
            sheetDragHandle = null,
            containerColor = Color.Transparent,
            sheetContent = {
                Box(
                    Modifier
                        .semantics {
                            testTagsAsResourceId = true
                            paneTitle = paneLabel
                            dismiss { dismiss(); true }
                        }
                        .testTag(CHAT_SHEET_TEST_TAG),
                ) {
                    TrackPageJank(pageName = chat::class.simpleName ?: "ChatNavKey")
                    ChatSheet(
                        itemId = chat.itemId,
                        splitIntro = chat.splitIntro,
                        onDismiss = dismiss,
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
            },
        ) {}
    }
}

/**
 * :baselineprofile은 com.android.test 모듈이라 프로젝트 모듈에 의존할 수 없어
 * `BaselineProfileGenerator.kt`·`ChatEntryBenchmarks.kt`가 이 문자열을 하드코딩으로 복제한다 — 리네임 시 동반 수정.
 */
private const val CHAT_SHEET_TEST_TAG = "chat_sheet"

private fun Navigator.navigateToPlanDay(date: String) = navigate(PlanNavKey(PlanRequest.ShowDay(date, newRequestId())))

private fun Navigator.navigateToTodo() = navigate(TodoNavKey)
