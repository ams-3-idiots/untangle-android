package com.untangle.app

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.viewModels
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Surface
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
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
import androidx.metrics.performance.JankStats
import androidx.navigation3.runtime.NavKey
import androidx.navigation3.runtime.entryProvider
import androidx.navigation3.runtime.rememberSaveableStateHolderNavEntryDecorator
import androidx.navigation3.ui.NavDisplay
import com.untangle.core.designsystem.component.UntangleBottomBar
import com.untangle.core.designsystem.component.UntangleBottomBarItem
import com.untangle.core.designsystem.component.UntangleBottomBarTangleItem
import com.untangle.core.designsystem.component.UntangleBottomSheet
import com.untangle.core.designsystem.component.UntangleSnackbar
import com.untangle.core.designsystem.theme.UntangleTheme
import com.untangle.core.analytics.event.api.AnalyticsHelper
import com.untangle.core.analytics.replay.api.SessionRecorder
import com.untangle.core.auth.AuthState
import com.untangle.core.deeplink.EntryLinkHandler
import com.untangle.core.navigation.Navigator
import com.untangle.core.navigation.key.ChatRoute
import com.untangle.core.navigation.key.NotificationSettingsRoute
import com.untangle.core.navigation.key.NoticeRoute
import com.untangle.core.navigation.key.PlanRoute
import com.untangle.core.navigation.key.PrivacyRoute
import com.untangle.core.navigation.key.SettingsRoute
import com.untangle.core.navigation.key.SplashRoute
import com.untangle.core.navigation.key.TopLevelRoute
import com.untangle.core.navigation.key.TimerRoute
import com.untangle.core.navigation.key.TodoRoute
import com.untangle.core.navigation.rememberNavigationState
import com.untangle.core.navigation.util.popTransition
import com.untangle.core.navigation.util.predictivePopTransition
import com.untangle.core.navigation.util.pushTransition
import com.untangle.core.ui.LocalAnalyticsHelper
import com.untangle.core.ui.LocalSessionRecorder
import com.untangle.core.ui.TrackPageJank
import com.untangle.core.ui.TrackScreenViewEvent
import com.untangle.core.ui.jank.JankReporter
import com.untangle.core.ui.jank.LocalJankReporter
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.untangle.app.navigation.TOP_LEVEL_NAV_ITEMS
import com.untangle.feature.login.presentation.login.loginEntry
import com.untangle.feature.chat.ChatSheet
import com.untangle.feature.notice.noticeEntry
import com.untangle.feature.settings.notificationSettingsEntry
import com.untangle.feature.settings.privacyEntry
import com.untangle.feature.settings.settingsEntry
import com.untangle.feature.plan.planEntry
import com.untangle.feature.splash.splashEntry
import com.untangle.feature.timer.timerEntry
import com.untangle.feature.todo.todoEntry
import dagger.hilt.android.AndroidEntryPoint
import javax.inject.Inject
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import untangle.ai.kr.R
import com.untangle.core.navigation.key.LoginRoute as LoginNavKey

@AndroidEntryPoint
class MainActivity : ComponentActivity() {

    @Inject
    lateinit var lazyStats: dagger.Lazy<JankStats>

    @Inject
    lateinit var jankReporter: JankReporter

    @Inject
    lateinit var analyticsHelper: AnalyticsHelper

    @Inject
    lateinit var sessionRecorder: SessionRecorder

    @Inject
    lateinit var entryLinkHandlers: Set<@JvmSuppressWildcards EntryLinkHandler>

    @OptIn(ExperimentalComposeUiApi::class)
    private val viewModel: MainActivityViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        sessionRecorder.start()

        if (savedInstanceState == null) handleEntryIntent(intent)
        setContent {
            CompositionLocalProvider(
                LocalJankReporter provides jankReporter,
                LocalAnalyticsHelper provides analyticsHelper,
                LocalSessionRecorder provides sessionRecorder,
            ) {
                UntangleTheme {
                    Surface(
                        modifier = Modifier
                            .fillMaxSize()
                            .semantics { testTagsAsResourceId = true },
                        color = UntangleTheme.colors.background.gray,
                    ) {
                        val authState by viewModel.authState.collectAsStateWithLifecycle()
                        val pendingDeepLink by viewModel.pendingDeepLink.collectAsStateWithLifecycle()
                        UntangleApp(
                            isSessionMissing = authState == AuthState.Unauthenticated,
                            entryLinkHandlers = entryLinkHandlers,
                            pendingDeepLink = pendingDeepLink,
                            onPendingDeepLinkTaken = viewModel::consumePendingDeepLink,
                        )
                    }
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)

        setIntent(intent)
        handleEntryIntent(intent)
    }

    override fun onResume() {
        super.onResume()
        lazyStats.get().isTrackingEnabled = true
    }

    override fun onPause() {
        super.onPause()
        lazyStats.get().isTrackingEnabled = false
    }

    override fun onStop() {
        super.onStop()
        jankReporter.onAppBackground()
    }

    private fun handleEntryIntent(intent: Intent?) {
        val data = intent?.data ?: return
        if (entryLinkHandlers.none { it.match(data) != null }) return
        viewModel.replacePendingDeepLink(data.toString())
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalComposeUiApi::class)
@Composable
private fun UntangleApp(
    isSessionMissing: Boolean,
    entryLinkHandlers: Set<EntryLinkHandler>,
    pendingDeepLink: String?,
    onPendingDeepLinkTaken: (String) -> Unit,
) {
    val navigator = rememberUntangleNavigator()
    val productBackStack = isProductBackStack(navigator.state.backStack)

    LaunchedEffect(isSessionMissing, productBackStack) {
        if (shouldNavigateToLogin(isSessionMissing, navigator.state.backStack)) {
            navigator.replaceAll(LoginNavKey)
        }
    }
    LaunchedEffect(pendingDeepLink, productBackStack) {
        openPendingDeepLinkIfReady(
            pendingDeepLink = pendingDeepLink,
            backStack = navigator.state.backStack,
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

    val topKey = navigator.state.backStack.lastOrNull()
    // 선택 모드에선 할 일 탭의 동작 막대가 하단 바를 대신한다. Route는 첫 프레임 뒤에야 알리므로, 회전해도
    // 선택이 남는 첫 프레임에 두 막대가 겹치지 않게 저장한다.
    var todoSelecting by rememberSaveable { mutableStateOf(false) }
    val showBottomBar = topKey is TopLevelRoute && !(topKey is TodoRoute && todoSelecting)
    TrackPageJank(pageName = topKey?.let { key -> key::class.simpleName } ?: "Unknown")
    TrackScreenViewEvent(screenName = topKey.analyticsScreenName())

    // 오버레이가 이미 열린 동안 잠그지 않으면 방금 띄운 챗을 인자 없는 자동 오픈이 갈아치운다.
    // 할 일 탭이 맨 위일 때만 연다 — 전환·예측 뒤로 가기 중에는 뒤에 깔린 홈도 컴포즈된다.
    // 값이 아니라 State로 넘기는 이유는 todoEntry의 KDoc 참조(Nav3 엔트리 캡처 staleness).
    val homeUncovered = rememberUpdatedState(topKey is TodoRoute && navigator.state.overlay == null)

    Scaffold(
        containerColor = Color.Transparent,
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        bottomBar = {
            if (showBottomBar) {
                UntangleBottomBar {
                    TOP_LEVEL_NAV_ITEMS.forEach { (navKey, navItem) ->
                        UntangleBottomBarItem(
                            selected = navKey::class == topKey?.let { it::class },
                            onClick = { navigator.navigate(navKey) },
                            icon = navItem.icon(),
                            label = stringResource(navItem.labelTextId),
                        )
                    }
                    UntangleBottomBarTangleItem(
                        label = stringResource(R.string.app_bottom_bar_label_chat),
                        onClick = { navigator.navigate(ChatRoute(source = "fab")) },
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
                backStack = navigator.state.backStack,
                onBack = navigator::goBack,
                entryDecorators = listOf(
                    rememberSaveableStateHolderNavEntryDecorator<NavKey>(),
                    rememberViewModelStoreNavEntryDecorator<NavKey>(),
                ),
                transitionSpec = pushTransition(),
                popTransitionSpec = popTransition(),
                predictivePopTransitionSpec = predictivePopTransition(),
                entryProvider = entryProvider {
                    splashEntry(
                        onNavigateToApp = navigator::removePreStartRoutes,
                        onNavigateToLogin = { navigator.replaceAll(LoginNavKey) },
                    )
                    loginEntry(
                        onLoginCompleted = { navigator.replaceAll(TodoRoute) },
                    )
                    todoEntry(
                        onNavigate = navigator::navigate,
                        onShowSnackbar = onShowSnackbar,
                        homeUncovered = homeUncovered,
                        onSelectionModeChange = { todoSelecting = it },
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
                },
            )
        }
    }

    (navigator.state.overlay as? ChatRoute)?.let { chat ->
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
            TrackPageJank(pageName = chat::class.simpleName ?: "ChatRoute")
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

@Composable
internal fun rememberUntangleNavigator(): Navigator {
    val state = rememberNavigationState(
        initialKey = SplashRoute,
        startKey = TodoRoute,
        topLevelKeys = TOP_LEVEL_NAV_ITEMS.keys.mapTo(mutableSetOf()) { it::class },
        overlayKeys = setOf(ChatRoute::class),
        preStartKeys = setOf(SplashRoute::class, LoginNavKey::class),
    )
    return remember(state) { Navigator(state) }
}

internal fun isProductBackStack(backStack: Iterable<NavKey>): Boolean =
    backStack.any { it == TodoRoute } &&
        backStack.none { it == SplashRoute || it == LoginNavKey }

internal fun shouldNavigateToLogin(
    isSessionMissing: Boolean,
    backStack: Iterable<NavKey>,
): Boolean = isSessionMissing && isProductBackStack(backStack)

internal fun openPendingDeepLinkIfReady(
    pendingDeepLink: String?,
    backStack: Iterable<NavKey>,
    entryLinkHandlers: Iterable<EntryLinkHandler>,
    navigate: (NavKey) -> Unit,
    onPendingDeepLinkTaken: (String) -> Unit,
) {
    val encoded = pendingDeepLink ?: return
    if (!isProductBackStack(backStack)) return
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
    SplashRoute -> "splash"
    LoginNavKey -> "login"
    is TodoRoute -> "home"
    is PlanRoute -> "plan"
    SettingsRoute -> "settings"
    PrivacyRoute -> "privacy"
    NotificationSettingsRoute -> "notification_settings"
    NoticeRoute -> "notice"
    is TimerRoute -> "timer"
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
