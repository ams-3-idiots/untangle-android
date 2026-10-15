package com.untangle.app.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalAccessibilityManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.testTagsAsResourceId
import androidx.compose.ui.unit.dp
import androidx.core.net.toUri
import androidx.lifecycle.viewmodel.navigation3.rememberViewModelStoreNavEntryDecorator
import androidx.navigation3.runtime.NavEntry
import androidx.navigation3.runtime.NavKey
import androidx.navigation3.runtime.entryProvider
import androidx.navigation3.runtime.rememberDecoratedNavEntries
import androidx.navigation3.runtime.rememberSaveableStateHolderNavEntryDecorator
import androidx.navigation3.ui.NavDisplay
import com.untangle.app.navigation.TOP_LEVEL_NAV_ITEMS
import com.untangle.core.deeplink.EntryLinkHandler
import com.untangle.core.designsystem.component.UntangleBottomBar
import com.untangle.core.designsystem.component.UntangleBottomBarItem
import com.untangle.core.designsystem.component.UntangleBottomBarTangleItem
import com.untangle.core.designsystem.component.UntangleBottomSheet
import com.untangle.core.designsystem.component.UntangleSnackbar
import com.untangle.core.designsystem.theme.UntangleTheme
import com.untangle.core.navigation.NavigationState
import com.untangle.core.navigation.util.popTransition
import com.untangle.core.navigation.util.predictivePopTransition
import com.untangle.core.navigation.util.pushTransition
import com.untangle.core.ui.LocalAnalyticsHelper
import com.untangle.core.ui.TrackPageJank
import com.untangle.core.ui.TrackScreenViewEvent
import com.untangle.feature.chat.ChatSheet
import com.untangle.feature.chat.api.ChatNavKey
import com.untangle.feature.chat.api.navigateToChat
import com.untangle.feature.login.api.LoginNavKey
import com.untangle.feature.login.api.navigateToLogin
import com.untangle.feature.login.presentation.login.loginEntry
import com.untangle.feature.notice.api.NoticeNavKey
import com.untangle.feature.notice.noticeEntry
import com.untangle.feature.plan.api.PlanNavKey
import com.untangle.feature.plan.planEntry
import com.untangle.feature.settings.api.NotificationSettingsNavKey
import com.untangle.feature.settings.api.PrivacyNavKey
import com.untangle.feature.settings.api.SettingsNavKey
import com.untangle.feature.settings.notificationSettingsEntry
import com.untangle.feature.settings.privacyEntry
import com.untangle.feature.settings.settingsEntry
import com.untangle.feature.splash.api.SplashNavKey
import com.untangle.feature.splash.splashEntry
import com.untangle.feature.timer.api.TimerNavKey
import com.untangle.feature.timer.timerEntry
import com.untangle.feature.todo.api.TodoNavKey
import com.untangle.feature.todo.todoEntry
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import untangle.ai.kr.R

@OptIn(ExperimentalMaterial3Api::class, ExperimentalComposeUiApi::class)
@Composable
internal fun UntangleApp(
    isSessionMissing: Boolean,
    entryLinkHandlers: Set<EntryLinkHandler>,
    pendingDeepLink: String?,
    onPendingDeepLinkTaken: (String) -> Unit,
) {
    val appState = rememberUntangleAppState()
    val navigator = appState.navigator
    val isProductScreen = !navigator.state.isPreStart

    LaunchedEffect(isSessionMissing, isProductScreen) {
        if (isSessionMissing && isProductScreen) {
            navigator.navigateToLogin()
        }
    }
    LaunchedEffect(pendingDeepLink, isProductScreen) {
        openPendingDeepLinkIfReady(
            pendingDeepLink = pendingDeepLink,
            isProductScreen = isProductScreen,
            entryLinkHandlers = entryLinkHandlers,
            navigate = navigator::navigate,
            onPendingDeepLinkTaken = onPendingDeepLinkTaken,
        )
    }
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
        splashEntry(
            onNavigateToApp = navigator::removePreStartRoutes,
            onNavigateToLogin = navigator::navigateToLogin,
        )
        loginEntry(
            onLoginCompleted = { navigator.replaceAll(TodoNavKey) },
        )
        todoEntry(
            onNavigate = navigator::navigate,
            onShowSnackbar = onShowSnackbar,
            homeUncovered = homeUncovered,
            onSelectionModeChange = { appState.todoSelecting = it },
        )
        settingsEntry(
            onBack = navigator::goBack,
            onNavigate = navigator::navigate,
            onShowSnackbar = onShowSnackbar,
        )
        privacyEntry(onBack = navigator::goBack)
        notificationSettingsEntry(onBack = navigator::goBack)
        timerEntry(onBack = navigator::goBack)
        noticeEntry(onBack = navigator::goBack)
        planEntry(
            onNavigate = navigator::navigate,
            onShowSnackbar = onShowSnackbar,
        )
    }

    Scaffold(
        containerColor = Color.Transparent,
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        bottomBar = {
            if (showBottomBar) {
                UntangleBottomBar {
                    TOP_LEVEL_NAV_ITEMS.forEach { (navKey, navItem) ->
                        UntangleBottomBarItem(
                            selected = navKey::class == appState.currentTab?.let { it::class },
                            onClick = { navigator.navigate(navKey) },
                            icon = navItem.icon(),
                            label = stringResource(navItem.labelTextId),
                        )
                    }
                    UntangleBottomBarTangleItem(
                        label = stringResource(R.string.app_bottom_bar_label_chat),
                        onClick = { navigator.navigateToChat(source = "fab") },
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
                snackbar = { data ->
                    val accessibilityManager = LocalAccessibilityManager.current
                    LaunchedEffect(data) {
                        delay(
                            accessibilityManager?.calculateRecommendedTimeoutMillis(
                                SNACKBAR_DURATION_MILLIS,
                                containsIcons = true,
                                containsText = true,
                                containsControls = data.visuals.actionLabel != null,
                            ) ?: SNACKBAR_DURATION_MILLIS,
                        )
                        data.dismiss()
                    }
                    UntangleSnackbar(data)
                },
            )
        },
    ) { padding ->
        // consume이 없으면 하단 바가 이미 차지한 내비 영역을 안쪽 화면의 navigationBarsPadding()이 한 번 더 받는다.
        Box(modifier = Modifier.padding(padding).consumeWindowInsets(padding)) {
            NavDisplay(
                entries = rememberTabAwareEntries(navigator.state, entryProvider),
                onBack = navigator::goBack,
                transitionSpec = pushTransition(),
                popTransitionSpec = popTransition(),
                predictivePopTransitionSpec = predictivePopTransition(),
            )
        }
    }

    (navigator.state.overlay as? ChatNavKey)?.let { chat ->
        val analytics = LocalAnalyticsHelper.current
        val chatSheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        val chatSheetScope = rememberCoroutineScope()
        UntangleBottomSheet(
            onDismissRequest = navigator::dismissOverlay,
            modifier = Modifier
                .semantics { testTagsAsResourceId = true }
                .testTag(CHAT_SHEET_TEST_TAG),
            sheetState = chatSheetState,
            contentPadding = PaddingValues(0.dp),
            showDragHandle = false,
        ) {
            TrackPageJank(pageName = chat::class.simpleName ?: "ChatNavKey")
            ChatSheet(
                itemId = chat.itemId,
                splitIntro = chat.splitIntro,
                onDismiss = {
                    chatSheetScope.launch { chatSheetState.hide() }.invokeOnCompletion {
                        if (!chatSheetState.isVisible) navigator.dismissOverlay()
                    }
                },
                onOpened = {
                    analytics.logEvent(
                        "chat_opened",
                        mapOf("source" to chat.source, "onboarding" to false),
                    )
                },
                onNavigate = { key ->
                    chatSheetScope.launch { chatSheetState.hide() }.invokeOnCompletion { navigator.navigate(key) }
                },
            )
        }
    }
}

/**
 * 그려지지 않는 스택도 매번 꾸며야 그 스택의 entry가 빠진 것으로 보이지 않아 ViewModel과 저장 상태가 남는다.
 * 데코레이터는 스택마다 따로 둔다.
 */
@Composable
internal fun rememberTabAwareEntries(
    state: NavigationState,
    entryProvider: (NavKey) -> NavEntry<NavKey>,
): List<NavEntry<NavKey>> {
    val entriesByStack = state.stacks.map { stack ->
        rememberDecoratedNavEntries(
            backStack = stack,
            entryDecorators = listOf(
                rememberSaveableStateHolderNavEntryDecorator<NavKey>(),
                rememberViewModelStoreNavEntryDecorator<NavKey>(),
            ),
            entryProvider = entryProvider,
        )
    }
    return state.stacksInUse.flatMap { entriesByStack[it] }
}

internal fun openPendingDeepLinkIfReady(
    pendingDeepLink: String?,
    isProductScreen: Boolean,
    entryLinkHandlers: Iterable<EntryLinkHandler>,
    navigate: (NavKey) -> Unit,
    onPendingDeepLinkTaken: (String) -> Unit,
) {
    val encoded = pendingDeepLink ?: return
    if (!isProductScreen) return
    val uri = encoded.toUri()
    val destination = entryLinkHandlers.firstNotNullOfOrNull { it.match(uri) } ?: return
    navigate(destination)
    onPendingDeepLinkTaken(encoded)
}

/**
 * NavKey의 `simpleName`을 쓰지 않는 이유는 그것이 코드 심볼이라 클래스를 리네임하면 분석
 * 택소노미가 조용히 바뀌기 때문 — 값은 여기 고정한다. 새 백스택 목적지는 여기 등재해야 하며,
 * 빠지면 `unknown`으로 뭉친다.
 */
internal fun NavKey?.analyticsScreenName(): String = when (this) {
    SplashNavKey -> "splash"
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

/**
 * :baselineprofile은 com.android.test 모듈이라 프로젝트 모듈에 의존할 수 없어
 * `BaselineProfileGenerator.kt`가 이 문자열을 하드코딩으로 복제한다 — 리네임 시 동반 수정.
 */
private const val CHAT_SHEET_TEST_TAG = "chat_sheet"

/** `BaselineProfileGenerator.kt`가 이 문자열을 하드코딩으로 복제한다 — 리네임 시 동반 수정. */
private const val CHAT_FAB_TEST_TAG = "chat_fab"

private const val SNACKBAR_DURATION_MILLIS = 3_000L
