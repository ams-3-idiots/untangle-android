package com.untangle.app.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.hideFromAccessibility
import androidx.compose.ui.semantics.semantics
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
import com.untangle.core.ui.TrackPageJank
import com.untangle.core.ui.TrackScreenViewEvent
import com.untangle.feature.chat.ChatRoute
import com.untangle.feature.chat.api.ChatNavKey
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
import untangle.ai.kr.R

@Composable
internal fun UntangleApp(
    authState: AuthState,
    isStartupComplete: Boolean,
    onReady: () -> Unit,
    entryLinkHandlers: Set<EntryLinkHandler>,
    pendingDeepLink: String?,
    onPendingDeepLinkTaken: (String) -> Unit,
    content: @Composable (UntangleAppState) -> Unit = { UntangleAppContent(it) },
) {
    if (authState == AuthState.Loading) return
    val isSessionMissing = authState == AuthState.Unauthenticated
    val appState = rememberUntangleAppState(if (isSessionMissing) LoginNavKey else TodoNavKey)
    val navigator = appState.navigator
    val isProductScreen = !navigator.state.isPreStart
    val shouldExitRestoredLogin = !isStartupComplete && !isSessionMissing && !isProductScreen
    val destination = remember(pendingDeepLink, authState, isProductScreen, entryLinkHandlers) {
        pendingDeepLink?.takeIf { !isSessionMissing && isProductScreen }?.toUri()?.let { uri ->
            entryLinkHandlers.firstNotNullOfOrNull { it.match(uri) }
        }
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

    // 스플래시가 pre-draw를 막으므로 onDraw에서 준비 완료를 알리면 해제되지 않는다.
    Box(
        modifier = Modifier.fillMaxSize().onGloballyPositioned { onReady() },
    ) {
        content(appState)
    }
}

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
    val showBottomBar = appState.showBottomBar
    TrackPageJank(pageName = topKey?.let { key -> key::class.simpleName } ?: "Unknown")
    TrackScreenViewEvent(screenName = topKey.analyticsScreenName())

    // 오버레이가 이미 열린 동안 잠그지 않으면 방금 띄운 챗을 인자 없는 자동 오픈이 갈아치운다.
    // 할 일 탭이 맨 위일 때만 연다 — 전환·예측 뒤로 가기 중에는 뒤에 깔린 홈도 컴포즈된다.
    // 값이 아니라 State로 넘기는 이유는 todoEntry의 KDoc 참조(Nav3 엔트리 캡처 staleness).
    val homeUncovered = rememberUpdatedState(topKey is TodoNavKey && navigator.state.overlay == null)
    val entryProvider = entryProvider {
        loginEntry(navigator)
        todoEntry(
            navigator = navigator,
            onShowSnackbar = onShowSnackbar,
            homeUncovered = homeUncovered,
            onSelectionModeChange = { appState.todoSelecting = it },
        )
        settingsEntry(navigator, onShowSnackbar)
        timerEntry(navigator)
        noticeEntry(navigator)
        planEntry(navigator, onShowSnackbar)
    }

    Scaffold(
        modifier = Modifier.semantics {
            if (navigator.state.overlay is ChatNavKey) hideFromAccessibility()
        },
        containerColor = Color.Transparent,
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        bottomBar = {
            if (showBottomBar) {
                UntangleBottomBar {
                    TOP_LEVEL_NAV_ITEMS.forEach { (navKey, navItem) ->
                        UntangleBottomBarItem(
                            selected = navKey::class == appState.currentTopLevel?.let { it::class },
                            onClick = { navigator.navigate(navKey) },
                            icon = navItem.icon(),
                            label = stringResource(navItem.labelTextId),
                        )
                    }
                    UntangleBottomBarTangleItem(
                        label = stringResource(R.string.app_bottom_bar_label_chat),
                        onClick = { navigator.navigate(ChatNavKey(source = "fab")) },
                        modifier = Modifier.testTag(CHAT_FAB_TEST_TAG),
                    )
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

    ChatRoute(navigator)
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
    else -> "unknown"
}

/** `BaselineProfileGenerator.kt`·`ChatEntryBenchmarks.kt`가 이 문자열을 하드코딩으로 복제한다 — 리네임 시 동반 수정. */
private const val CHAT_FAB_TEST_TAG = "chat_fab"

