package com.untangle.app.ui

import android.annotation.SuppressLint
import android.os.Build
import android.view.WindowManager
import androidx.activity.compose.LocalActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.isImeVisible
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.core.net.toUri
import androidx.navigation3.runtime.NavKey
import androidx.navigation3.runtime.entryProvider
import com.untangle.app.navigation.TOP_LEVEL_NAV_ITEMS
import com.untangle.core.auth.AuthState
import com.untangle.core.deeplink.EntryLinkHandler
import com.untangle.core.designsystem.component.UntangleBottomBar
import com.untangle.core.designsystem.component.UntangleBottomBarItem
import com.untangle.core.designsystem.component.UntangleBottomBarTangleItem
import com.untangle.core.designsystem.component.UntangleSnackbar
import com.untangle.core.designsystem.theme.UntangleTheme
import com.untangle.core.navigation.request.newRequestId
import com.untangle.core.ui.TrackPageJank
import com.untangle.core.ui.TrackScreenViewEvent
import com.untangle.feature.chat.chatEntry
import com.untangle.feature.chat.api.ChatNavKey
import com.untangle.feature.chat.api.ChatRequest
import com.untangle.feature.login.api.LoginNavKey
import com.untangle.feature.login.loginEntry
import com.untangle.feature.notice.api.NoticeNavKey
import com.untangle.feature.notice.noticeEntry
import com.untangle.feature.plan.api.PlanNavKey
import com.untangle.feature.plan.planEntry
import com.untangle.feature.settings.api.NotificationSettingsNavKey
import com.untangle.feature.settings.api.PrivacyNavKey
import com.untangle.feature.settings.api.SettingsNavKey
import com.untangle.feature.settings.settingsEntry
import com.untangle.feature.timer.api.TimerNavKey
import com.untangle.feature.timer.timerEntry
import com.untangle.feature.todo.api.TodoNavKey
import com.untangle.feature.todo.todoEntry
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.withTimeoutOrNull

@Composable
internal fun UntangleApp(
    authState: AuthState,
    isStartupComplete: Boolean,
    onReady: () -> Unit,
    entryLinkHandlers: Set<EntryLinkHandler>,
    pendingDeepLink: String?,
    onPendingDeepLinkTaken: (String) -> Unit,
    todayTodosExist: suspend () -> Boolean,
    content: @Composable (UntangleAppState) -> Unit = { UntangleAppContent(it) },
) {
    if (authState == AuthState.Loading) return
    val isSessionMissing = authState == AuthState.Unauthenticated
    val appState = rememberUntangleAppState(if (isSessionMissing) LoginNavKey else TodoNavKey)
    val navigator = appState.navigator
    val isProductScreen = !navigator.state.isPreStart
    val shouldExitRestoredLogin = !isStartupComplete && !isSessionMissing && !isProductScreen
    // 판정 중에 온 링크는 판정이 끝난 뒤에 적용해야 시작 탭 키에 덮이지 않는다.
    val destination = remember(pendingDeepLink, authState, isProductScreen, entryLinkHandlers, appState.isStartTabPending) {
        pendingDeepLink?.takeIf { !isSessionMissing && isProductScreen && !appState.isStartTabPending }?.toUri()?.let { uri ->
            entryLinkHandlers.firstNotNullOfOrNull { it.match(uri) }
        }
    }
    val currentPendingDeepLink by rememberUpdatedState(pendingDeepLink)
    val currentSessionMissing by rememberUpdatedState(isSessionMissing)
    LaunchedEffect(appState.isStartTabPending) {
        if (!appState.isStartTabPending) return@LaunchedEffect
        // 외부 진입 링크가 있으면 링크 목적지가 판정보다 앞선다.
        val startKey = if (currentPendingDeepLink == null) startTabKey(todayTodosExist) else null
        if (!currentSessionMissing) {
            navigator.removePreStartRoutes()
            if (currentPendingDeepLink == null) startKey?.let(navigator::navigate)
        }
        appState.isStartTabPending = false
    }
    LaunchedEffect(isSessionMissing, isProductScreen, shouldExitRestoredLogin, pendingDeepLink, destination) {
        if (isSessionMissing && isProductScreen) {
            navigator.replaceAll(LoginNavKey)
        } else if (shouldExitRestoredLogin) {
            navigator.removePreStartRoutes()
        } else if (destination != null) {
            navigator.navigate(destination)
            pendingDeepLink?.let(onPendingDeepLinkTaken)
        }
    }
    if (isSessionMissing && isProductScreen) return
    if (shouldExitRestoredLogin) return
    if (!isStartupComplete && destination != null) return
    if (!isStartupComplete && appState.isStartTabPending) return

    // 스플래시가 pre-draw를 막으므로 onDraw에서 준비 완료를 알리면 해제되지 않는다.
    Box(
        modifier = Modifier.fillMaxSize().onGloballyPositioned { onReady() },
    ) {
        content(appState)
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun UntangleAppContent(appState: UntangleAppState) {
    val navigator = appState.navigator
    val snackbarHostState = remember { SnackbarHostState() }

    val onShowSnackbar: suspend (String, String?) -> Boolean = { message, actionLabel ->
        snackbarHostState.showSnackbar(
            message = message,
            actionLabel = actionLabel,
            duration = SnackbarDuration.Indefinite,
        ) == SnackbarResult.ActionPerformed
    }

    val topKey = appState.topKey
    // 채팅 입력바는 키보드 위로 올라가므로, 하단 바가 남으면 그 사이에 끼어 입력바를 가린다.
    val showBottomBar = appState.showBottomBar && !(topKey is ChatNavKey && WindowInsets.isImeVisible)
    ChatSoftInputMode(enabled = topKey is ChatNavKey)
    TrackPageJank(pageName = topKey?.let { key -> key::class.simpleName } ?: "Unknown")
    TrackScreenViewEvent(screenName = topKey.analyticsScreenName())

    val entryProvider = entryProvider {
        loginEntry(onLoginCompleted = appState::onLoginCompleted)
        todoEntry(
            navigator = navigator,
            onShowSnackbar = onShowSnackbar,
            onSelectionModeChange = { appState.todoSelecting = it },
        )
        settingsEntry(navigator, onShowSnackbar)
        timerEntry(navigator)
        noticeEntry(navigator)
        planEntry(navigator, onShowSnackbar)
        chatEntry(navigator, onShowSnackbar)
    }

    Scaffold(
        containerColor = Color.Transparent,
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        bottomBar = {
            if (showBottomBar) {
                UntangleBottomBar {
                    TOP_LEVEL_NAV_ITEMS.forEach { (navKey, navItem) ->
                        val selected = navKey::class == appState.currentTopLevel?.let { it::class }
                        val onClick = { navigator.navigate(navKey) }
                        val label = stringResource(navItem.labelTextId)
                        val icon = navItem.icon
                        if (icon == null) {
                            UntangleBottomBarTangleItem(
                                selected = selected,
                                onClick = onClick,
                                label = label,
                                modifier = Modifier.testTag(CHAT_FAB_TEST_TAG),
                            )
                        } else {
                            UntangleBottomBarItem(selected = selected, onClick = onClick, icon = icon(), label = label)
                        }
                    }
                }
            }
        },
        snackbarHost = {
            val dimens = UntangleTheme.dimens
            // 하단 바가 보이면 Scaffold가 스낵바를 바 위에 놓고, 바가 내비 영역을 이미 품는다.
            SnackbarHost(
                hostState = snackbarHostState,
                modifier = Modifier
                    .then(if (showBottomBar) Modifier else Modifier.navigationBarsPadding())
                    .padding(start = dimens.space4, end = dimens.space4, bottom = dimens.space3),
                snackbar = { UntangleSnackbar(it) },
            )
        },
    ) { padding ->
        AppNavDisplay(
            navigator = navigator,
            entryProvider = entryProvider,
            padding = padding,
        )
    }
}

/**
 * 채팅 탭이 맨 위인 동안만 창의 키보드 조정을 바꾼다. API 30 이상은 입력바를 `imePadding`이 올리므로 창을 함께 밀지
 * 않고, API 28·29는 IME 인셋을 받으려면 resize가 필요하다. 다른 탭은 매니페스트의 `adjustPan` 위에서 그린다.
 */
@Composable
private fun ChatSoftInputMode(enabled: Boolean) {
    if (!enabled) return
    val window = checkNotNull(LocalActivity.current).window
    DisposableEffect(window) {
        val previous = window.attributes.softInputMode
        val adjustment = if (Build.VERSION.SDK_INT >= 30) {
            WindowManager.LayoutParams.SOFT_INPUT_ADJUST_NOTHING
        } else {
            @Suppress("DEPRECATION")
            WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE
        }
        window.attributes = window.attributes.apply {
            // 조정 비트만 바꾸고 상태 비트는 남긴다. lint는 마스크 상수를 허용 값이 아니라고 오판한다.
            @SuppressLint("WrongConstant")
            softInputMode =(previous and WindowManager.LayoutParams.SOFT_INPUT_MASK_ADJUST.inv()) or adjustment
        }
        onDispose { window.attributes = window.attributes.apply { softInputMode = previous } }
    }
}

/**
 * NavKey의 `simpleName`을 쓰지 않는 이유는 그것이 코드 심볼이라 클래스를 리네임하면 분석
 * 택소노미가 조용히 바뀌기 때문 — 값은 여기 고정한다. 새 백스택 목적지는 여기 등재해야 하며,
 * 빠지면 `unknown`으로 뭉친다.
 */
internal fun NavKey?.analyticsScreenName(): String = when (this) {
    LoginNavKey -> "login"
    is TodoNavKey -> "home"
    is PlanNavKey -> "plan"
    SettingsNavKey -> "settings"
    PrivacyNavKey -> "privacy"
    NotificationSettingsNavKey -> "notification_settings"
    NoticeNavKey -> "notice"
    is TimerNavKey -> "timer"
    is ChatNavKey -> "chat"
    else -> "unknown"
}

// 시간을 넘긴 읽기는 취소되므로 늦게 끝나도 할 일 탭에서 시작한 화면을 바꾸지 않는다.
internal suspend fun startTabKey(todayTodosExist: suspend () -> Boolean): NavKey? {
    val exist = try {
        withTimeoutOrNull(START_TAB_TIMEOUT_MS) { todayTodosExist() }
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        null
    }
    return if (exist == false) ChatNavKey(ChatRequest(newRequestId(), source = SOURCE_AUTO_EMPTY)) else null
}

internal const val START_TAB_TIMEOUT_MS = 1_000L

private const val SOURCE_AUTO_EMPTY = "auto_empty"

/** `BaselineProfileGenerator.kt`·`ChatEntryBenchmarks.kt`가 이 문자열을 하드코딩으로 복제한다 — 리네임 시 동반 수정. */
private const val CHAT_FAB_TEST_TAG = "chat_fab"

