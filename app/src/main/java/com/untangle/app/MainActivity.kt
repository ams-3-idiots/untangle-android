package com.untangle.app

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalAccessibilityManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.testTagsAsResourceId
import androidx.compose.ui.unit.dp
import androidx.core.net.toUri
import androidx.lifecycle.compose.LifecycleResumeEffect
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
import com.untangle.core.navigation.key.PlanRoute
import com.untangle.core.navigation.key.PrivacyRoute
import com.untangle.core.navigation.key.SettingsRoute
import com.untangle.core.navigation.key.SplashRoute
import com.untangle.core.navigation.key.TabRoute
import com.untangle.core.navigation.key.TimerRoute
import com.untangle.core.navigation.key.TodoRoute
import com.untangle.core.navigation.rememberNavigator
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
        // Clarity requires initialization from the startup activity's onCreate specifically, not
        // from Application. Activity re-creation re-enters here; the seam absorbs the repeat.
        sessionRecorder.start()
        // 회전·프로세스 복원(savedInstanceState != null)은 새 탭이 아니다 — 매번 세면 재생성마다
        // 같은 알림 오픈이 중복 집계된다.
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
                            // UiAutomator(:baselineprofile)가 By.res(tag)로 찾을 수 있도록
                            // 이 루트 아래 모든 testTag를 리소스 id로 노출한다.
                            .semantics { testTagsAsResourceId = true },
                        color = UntangleTheme.colors.background.gray,
                    ) {
                        val notificationPermissionPending by
                            viewModel.notificationPermissionPending.collectAsStateWithLifecycle()
                        val pendingDeepLink by viewModel.pendingDeepLink.collectAsStateWithLifecycle()
                        val authState by viewModel.authState.collectAsStateWithLifecycle()
                        UntangleApp(
                            authState = authState,
                            currentAuthState = { viewModel.authState.value },
                            currentPendingDeepLink = { viewModel.pendingDeepLink.value },
                            onRestartApplication = { pendingDeepLink ->
                                restartApplication(this@MainActivity, pendingDeepLink)
                            },
                            notificationPermissionPending = notificationPermissionPending,
                            onNotificationPermissionRequested =
                                viewModel::markNotificationPermissionRequested,
                            onNotificationPermissionResult = viewModel::onNotificationPermissionResult,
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
        // setIntent 없이는 Activity의 intent 프로퍼티가 예전 값에 머문다.
        setIntent(intent)
        handleEntryIntent(intent)
    }

    override fun onResume() {
        super.onResume()
        lazyStats.get().isTrackingEnabled = true
        viewModel.updateNotificationPermission(
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) null
            else checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS) ==
                PackageManager.PERMISSION_GRANTED,
        )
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

/**
 * Chat 오버레이 시트는 자기 window에 그려져 이 Scaffold의 SnackbarHost가 그 뒤에 깔린다 —
 * [ChatSheet]은 자기 스낵바를 직접 띄우고 메시지 콜백을 받지 않는다.
 *
 * TODO(네트워크 모니터): AI 호출 전 능동 연결 감지는 미도입 — 현재는 chat Repository의
 *  IOException 반응형 처리뿐. 도입 시 core:network 소관.
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalComposeUiApi::class)
@Composable
private fun UntangleApp(
    authState: AuthState,
    currentAuthState: () -> AuthState,
    currentPendingDeepLink: () -> String?,
    onRestartApplication: (String?) -> Unit,
    notificationPermissionPending: Boolean,
    onNotificationPermissionRequested: () -> Unit,
    onNotificationPermissionResult: (Boolean) -> Unit,
    entryLinkHandlers: Set<EntryLinkHandler>,
    pendingDeepLink: String?,
    onPendingDeepLinkTaken: (String) -> Unit,
) {
    val navigator = rememberNavigator()
    val productBackStackReady = canOpenPendingDeepLink(navigator.state.backStack)
    val latestAuthState by rememberUpdatedState(currentAuthState)
    val latestPendingDeepLink by rememberUpdatedState(currentPendingDeepLink)
    LifecycleResumeEffect(authState, pendingDeepLink, productBackStackReady) {
        executeCurrentSessionEntryAction(
            currentAuthState = latestAuthState,
            currentPendingDeepLink = latestPendingDeepLink,
            currentProductBackStackReady = {
                canOpenPendingDeepLink(navigator.state.backStack)
            },
            onRestartApplication = onRestartApplication,
            onOpenPendingDeepLink = { resolvedPendingDeepLink ->
                openPendingDeepLinkIfReady(
                    pendingDeepLink = resolvedPendingDeepLink,
                    backStack = navigator.state.backStack,
                    entryLinkHandlers = entryLinkHandlers,
                    openFromOutside = navigator::openFromOutside,
                    onPendingDeepLinkTaken = onPendingDeepLinkTaken,
                )
            },
        )
        onPauseOrDispose { }
    }
    val snackbarHostState = remember { SnackbarHostState() }

    RequestNotificationPermissionEffect(
        shouldRequest = shouldRequestNotificationPermission(
            notificationPermissionPending = notificationPermissionPending,
            backStack = navigator.state.backStack,
        ),
        onRequested = onNotificationPermissionRequested,
        onResult = onNotificationPermissionResult,
    )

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
    val showBottomBar = topKey is TabRoute && !(topKey is TodoRoute && todoSelecting)
    TrackPageJank(pageName = topKey?.let { key -> key::class.simpleName } ?: "Unknown")
    TrackScreenViewEvent(screenName = topKey.analyticsScreenName())

    // 오버레이가 이미 열린 동안 잠그지 않으면 방금 띄운 챗을 인자 없는 자동 오픈이 갈아치운다.
    // 할 일 탭이 맨 위일 때만 연다 — 전환·예측 뒤로 가기 중에는 뒤에 깔린 홈도 컴포즈된다.
    // 값이 아니라 State로 넘기는 이유는 todoEntry의 KDoc 참조(Nav3 엔트리 캡처 staleness).
    val homeUncovered = rememberUpdatedState(topKey is TodoRoute && navigator.state.chatOverlay == null)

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
                    // Short(4초)·Long(10초) 밖의 길이라 Indefinite로 띄우고 여기서 닫는다 — 줄을 선 동안이 아니라 뜬 뒤부터 잰다.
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
                // 시스템 back도 Navigator를 지난다 — 기본값은 백스택을 직접 pop해
                // "변이는 전부 Navigator 경유"(navigation-conventions §A)를 우회한다.
                // 스택이 1이면 goBack은 no-op이라 루트에서의 동작은 그대로다.
                onBack = navigator::goBack,
                // ViewModelStore 데코레이터가 있어야 엔트리의 hiltViewModel()이 Activity가
                // 아니라 그 목적지에 스코프된다(떠나면 정리). SaveableStateHolder를
                // 전제하므로 둘을 함께 넘긴다 — 명시하는 순간 기본값이 사라진다.
                entryDecorators = listOf(
                    rememberSaveableStateHolderNavEntryDecorator<NavKey>(),
                    rememberViewModelStoreNavEntryDecorator<NavKey>(),
                ),
                transitionSpec = pushTransition(),
                popTransitionSpec = popTransition(),
                // 스와이프 edge는 무시한다 — pop과 같은 모양이어야 한다.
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
                    // 개인정보·알림 설정 — 설정에서 push되는 일반 백스택 목적지.
                    privacyEntry(onBack = navigator::goBack)
                    notificationSettingsEntry(onBack = navigator::goBack)
                    timerEntry(onBack = navigator::goBack)
                    planEntry(
                        onNavigate = navigator::navigate,
                        onShowSnackbar = onShowSnackbar,
                    )
                },
            )
        }
    }

    navigator.state.chatOverlay?.let { chat ->
        val analytics = LocalAnalyticsHelper.current
        UntangleBottomSheet(
            onDismissRequest = navigator::dismissChat,
            // 시트는 자기 window라 루트의 testTagsAsResourceId가 닿지 않는다 — 다시 세운다.
            modifier = Modifier
                .semantics { testTagsAsResourceId = true }
                .testTag(CHAT_SHEET_TEST_TAG),
            contentPadding = PaddingValues(0.dp),
            showDragHandle = false,
        ) {
            TrackPageJank(pageName = chat::class.simpleName ?: "ChatRoute")
            ChatSheet(
                itemId = chat.itemId,
                splitIntro = chat.splitIntro,
                onDismiss = navigator::dismissChat,
                onOpened = {
                    analytics.logEvent(
                        "chat_opened",
                        mapOf("source" to chat.source, "onboarding" to false),
                    )
                },
            )
        }
    }
}

internal fun canOpenPendingDeepLink(backStack: Iterable<NavKey>): Boolean =
    backStack.any { it == TodoRoute } &&
        backStack.none { it == SplashRoute || it == LoginNavKey }

internal fun shouldRestartApplication(
    authState: AuthState,
    backStack: Iterable<NavKey>,
): Boolean = authState == AuthState.Unauthenticated && canOpenPendingDeepLink(backStack)

internal enum class SessionEntryAction {
    RestartApplication,
    OpenPendingDeepLink,
    None,
}

internal fun sessionEntryAction(
    authState: AuthState,
    productBackStackReady: Boolean,
    pendingDeepLink: String?,
): SessionEntryAction = when {
    authState == AuthState.Unauthenticated && productBackStackReady ->
        SessionEntryAction.RestartApplication
    pendingDeepLink != null && productBackStackReady -> SessionEntryAction.OpenPendingDeepLink
    else -> SessionEntryAction.None
}

internal fun executeCurrentSessionEntryAction(
    currentAuthState: () -> AuthState,
    currentPendingDeepLink: () -> String?,
    currentProductBackStackReady: () -> Boolean,
    onRestartApplication: (String?) -> Unit,
    onOpenPendingDeepLink: (String) -> Unit,
) {
    val pendingDeepLink = currentPendingDeepLink()
    when (
        sessionEntryAction(
            authState = currentAuthState(),
            productBackStackReady = currentProductBackStackReady(),
            pendingDeepLink = pendingDeepLink,
        )
    ) {
        SessionEntryAction.RestartApplication -> onRestartApplication(pendingDeepLink)
        SessionEntryAction.OpenPendingDeepLink ->
            onOpenPendingDeepLink(requireNotNull(pendingDeepLink))
        SessionEntryAction.None -> Unit
    }
}

internal fun restartApplication(
    context: Context,
    pendingDeepLink: String?,
) {
    val restartIntent = Intent.makeRestartActivityTask(
        ComponentName(context, MainActivity::class.java),
    ).apply {
        pendingDeepLink?.let { data = it.toUri() }
    }
    context.startActivity(
        restartIntent,
    )
}

internal fun shouldRequestNotificationPermission(
    notificationPermissionPending: Boolean,
    backStack: Iterable<NavKey>,
): Boolean = notificationPermissionPending && canOpenPendingDeepLink(backStack)

internal fun openPendingDeepLinkIfReady(
    pendingDeepLink: String?,
    backStack: Iterable<NavKey>,
    entryLinkHandlers: Iterable<EntryLinkHandler>,
    openFromOutside: (NavKey) -> Unit,
    onPendingDeepLinkTaken: (String) -> Unit,
) {
    val encoded = pendingDeepLink ?: return
    if (!canOpenPendingDeepLink(backStack)) return
    val uri = encoded.toUri()
    val destination = entryLinkHandlers.firstNotNullOfOrNull { it.match(uri) } ?: return
    openFromOutside(destination)
    onPendingDeepLinkTaken(encoded)
}

/**
 * API 33 미만은 런타임 알림 권한이 없어 launcher를 아예 만들지 않는다. 이미 허용된 상태에서는
 * `launch`가 대화상자 없이 즉시 답하므로, 그 경로에서 카운터가 올라가면 사용자가 본 적 없는
 * 요청이 설정 화면 몫까지 소진시킨다 — 그래서 요청 직전에 시스템 값을 확인한다.
 */
@Composable
private fun RequestNotificationPermissionEffect(
    shouldRequest: Boolean,
    onRequested: () -> Unit,
    onResult: (Boolean) -> Unit,
) {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return

    val context = LocalContext.current
    val launcher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission(),
        onResult = onResult,
    )
    LaunchedEffect(shouldRequest) {
        if (!shouldRequest) return@LaunchedEffect
        val granted = context.checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS) ==
            PackageManager.PERMISSION_GRANTED
        if (granted) return@LaunchedEffect
        onRequested()
        launcher.launch(android.Manifest.permission.POST_NOTIFICATIONS)
    }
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
