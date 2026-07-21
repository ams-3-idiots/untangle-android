package com.untangle.app

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.WindowInsets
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
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.testTagsAsResourceId
import androidx.compose.ui.unit.dp
import androidx.metrics.performance.JankStats
import androidx.navigation3.runtime.entryProvider
import androidx.navigation3.ui.NavDisplay
import com.untangle.core.designsystem.component.UntangleBottomSheet
import com.untangle.core.designsystem.theme.UntangleTheme
import com.untangle.core.navigation.ChatRoute
import com.untangle.core.navigation.Navigator
import com.untangle.core.navigation.rememberNavigator
import com.untangle.core.ui.TrackPageJank
import com.untangle.core.ui.jank.JankReporter
import com.untangle.core.ui.jank.LocalJankReporter
import com.untangle.feature.login.LoginGate
import com.untangle.feature.chat.ChatSheet
import com.untangle.feature.onboarding.OnboardingNameRoute
import com.untangle.feature.settings.settingsEntry
import com.untangle.feature.todo.archiveEntry
import com.untangle.feature.todo.todoEntry
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.launch
import javax.inject.Inject

@AndroidEntryPoint
class MainActivity : ComponentActivity() {

    /**
     * Lazily created so the JankStats instance (and its window listener) is only built
     * when first used in [onResume], not at injection time.
     */
    @Inject
    lateinit var lazyStats: dagger.Lazy<JankStats>

    /**
     * Singleton aggregation bucket fed by the JankStats listener (TEA-251). Exposed to
     * the composition via [LocalJankReporter] so core:ui's `TrackPageJank` /
     * `TrackScrollJank` can flush segments at page/scroll boundaries.
     */
    @Inject
    lateinit var jankReporter: JankReporter

    @OptIn(ExperimentalComposeUiApi::class)
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            CompositionLocalProvider(LocalJankReporter provides jankReporter) {
                UntangleTheme {
                    Surface(
                        modifier = Modifier
                            .fillMaxSize()
                            // Exposes every Compose testTag below this root as a resource id so
                            // UiAutomator (:baselineprofile) can find nodes via By.res(tag) [TEA-252].
                            .semantics { testTagsAsResourceId = true },
                        color = UntangleTheme.colors.background.gray,
                    ) {
                        // Mandatory Google login gate — the app content is composed only once a
                        // session exists AND the onboarding name step is done (splash while
                        // hydrating, login screen / name screen otherwise). The forced-logout
                        // path flows through this gate automatically. The onboarding name screen
                        // is owned by feature:onboarding and injected here as the gate's slot
                        // (feature↛feature — login never imports onboarding; only the app, the
                        // sole module that depends on features, wires the two together).
                        // justOnboarded is true only right after finishing the name step this
                        // session (#129) — the app uses it to auto-open the chat overlay exactly
                        // once.
                        LoginGate(onboarding = { OnboardingNameRoute() }) { justOnboarded ->
                            UntangleApp(autoOpenChat = justOnboarded)
                        }
                    }
                }
            }
        }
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
        // App is going to the background — force-flush the residual jank bucket so the
        // last segment isn't lost (frames stopped flowing at onPause's toggle anyway).
        jankReporter.onAppBackground()
    }
}

/**
 * Single integration point for the whole app. **One-tab navigation** — no bottom bar,
 * no multiple back stacks. All navigation state and verbs live in core:navigation's
 * [Navigator] (obtained via [rememberNavigator]); the app shell only *renders* what the
 * navigator exposes — a [NavDisplay] over the shared back stack (home = Todo, the
 * only back-stack destination) plus a [ModalBottomSheet] for the Chat overlay.
 *
 * Each feature receives the neutral `navigator::navigate` callback and emits only
 * core:navigation `NavKey`s. The [Navigator] is the single place that knows Chat is an
 * overlay rather than a back-stack destination (feature:chat supplies the sheet
 * *content* via [ChatSheet], not a NavDisplay entry). Features stay isolated and never
 * reference each other.
 *
 * **Snackbar hosting (NIA shape):** the app owns the single [SnackbarHostState] and hosts
 * it on a transparent [Scaffold] (containerColor transparent so the parent [Surface]'s
 * paper background still shows through; `contentWindowInsets = WindowInsets(0)` because the
 * content is drawn edge-to-edge and owns its own insets). Features never host their own
 * snackbar — they receive the `onShowSnackbar: suspend (String, String?) -> Boolean`
 * callback (e.g. [todoEntry]) and emit messages through it.
 * TODO 네트워크 모니터 통해서 사용자 오프라인 온라인 체크하기 -> AI 기능
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalComposeUiApi::class)
@Composable
private fun UntangleApp(autoOpenChat: Boolean) {
    val navigator = rememberNavigator()
    val snackbarHostState = remember { SnackbarHostState() }
    // Survives the Chat sheet leaving the composition (see the onShowMessage below).
    val appScope = rememberCoroutineScope()

    // 온보딩 확인 직후 이번 세션 1회만 빈 챗 오버레이를 자동 오픈(#129). login은 ChatRoute를
    // 모르므로(feature↛feature) 게이트는 justOnboarded 신호만 넘기고, 실제 오픈은 여기서
    // navigation-conventions의 chatOverlay 가로채기(navigate가 ChatRoute를 오버레이로 라우팅)
    // 그대로 수행한다. rememberSaveable 가드라 회전·프로세스 데스 재생성에 중복 오픈이 없고,
    // 이름이 이미 저장된 재실행은 autoOpenChat=false라 아무것도 하지 않는다.
    var chatAutoOpened by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(autoOpenChat) {
        if (autoOpenChat && !chatAutoOpened) {
            chatAutoOpened = true
            navigator.navigate(ChatRoute())
        }
    }

    // Single app-level snackbar entry point handed to features (NIA shape). Returns true
    // when the optional action was tapped; features currently pass a null action.
    val onShowSnackbar: suspend (String, String?) -> Boolean = { message, actionLabel ->
        snackbarHostState.showSnackbar(
            message = message,
            actionLabel = actionLabel,
            duration = SnackbarDuration.Short,
        ) == SnackbarResult.ActionPerformed
    }

    // Jank page attribution [TEA-251]: tag frames with the back-stack top's NavKey name
    // ("page" state) and drive the reporter's page segmentation. Keyed on the name, so a
    // top change re-runs enter/exit. The Chat overlay is tagged separately below — it is
    // an overlay, never a back-stack destination.
    val topPageName = navigator.state.backStack.lastOrNull()
        ?.let { key -> key::class.simpleName }
        ?: "Unknown"
    TrackPageJank(pageName = topPageName)

    Scaffold(
        // Transparent so the parent Surface's paper background shows through; content is
        // edge-to-edge and owns its own insets, so the Scaffold adds none (NIA shape).
        containerColor = Color.Transparent,
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        snackbarHost = {
            // Keep the snackbar clear of the gesture-nav bar (visual parity with the old
            // feature-local host that used navigationBarsPadding).
            SnackbarHost(
                hostState = snackbarHostState,
                modifier = Modifier.navigationBarsPadding(),
            )
        },
    ) { padding ->
        Box(modifier = Modifier.padding(padding)) {
            NavDisplay(
                backStack = navigator.state.backStack,
                entryProvider = entryProvider {
                    todoEntry(
                        onNavigate = navigator::navigate,
                        onShowSnackbar = onShowSnackbar,
                    )
                    // 보관함 (#99) — a back-stack destination reached from the home hamburger menu.
                    archiveEntry(
                        onNavigate = navigator::navigate,
                        onShowSnackbar = onShowSnackbar,
                    )
                    // Settings (#91): an ordinary back-stack destination pushed on top of home,
                    // reached from the home hamburger menu. Navigator.navigate handles the generic
                    // push; back pops via NavDisplay / navigator.goBack.
                    settingsEntry(
                        onBack = navigator::goBack,
                        onShowSnackbar = onShowSnackbar,
                    )
                },
            )
        }
    }

    navigator.state.chatOverlay?.let { chat ->
        UntangleBottomSheet(
            onDismissRequest = navigator::dismissChat,
            // The sheet renders in its own window, so the main-window root's
            // testTagsAsResourceId flag does not reach it — set it again on the sheet
            // root together with the benchmark tag [TEA-252].
            modifier = Modifier
                .semantics { testTagsAsResourceId = true }
                .testTag(CHAT_SHEET_TEST_TAG),
            // Full-bleed: ChatScreen owns its own header / list / input-strip padding.
            contentPadding = PaddingValues(0.dp),
        ) {
            // Overlay page attribution: while the sheet is up, jank belongs to Chat.
            // Pushes "ChatRoute" onto the reporter's page stack; dismissing pops back
            // to the underlying page without re-entering it.
            TrackPageJank(pageName = chat::class.simpleName ?: "ChatRoute")
            ChatSheet(
                itemId = chat.itemId,
                // 담기 shows this the instant it dismisses the sheet — so this composable leaves the
                // composition. Launch on the durable app scope (not the sheet's) as fire-and-forget
                // so the snackbar isn't cancelled with it. onShowSnackbar is the app-owned suspend
                // callback defined above.
                onShowMessage = { msg -> appScope.launch { onShowSnackbar(msg, null) } },
                onDismiss = navigator::dismissChat,
            )
        }
    }
}

/**
 * UiAutomator tag for the opened Chat overlay sheet (found via single-arg `By.res(tag)`
 * thanks to `testTagsAsResourceId`). :baselineprofile is a com.android.test module that
 * cannot depend on any project module, so `BaselineProfileGenerator.kt` keeps a hardcoded
 * copy of this string — keep them in sync when renaming [TEA-252].
 */
private const val CHAT_SHEET_TEST_TAG = "chat_sheet"
