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
import androidx.compose.material3.ModalBottomSheetProperties
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SheetValue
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
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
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
import com.untangle.core.navigation.Navigator
import com.untangle.core.navigation.rememberNavigator
import com.untangle.core.ui.TrackPageJank
import com.untangle.core.ui.jank.JankReporter
import com.untangle.core.ui.jank.LocalJankReporter
import com.untangle.feature.login.LoginGate
import com.untangle.feature.chat.ChatSheet
import com.untangle.feature.onboarding.OnboardingNameRoute
import com.untangle.feature.settings.settingsEntry
import com.untangle.feature.todo.RevisitHost
import com.untangle.feature.todo.archiveEntry
import com.untangle.feature.todo.todoEntry
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.flow.dropWhile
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
                        // onboardingChatPending is true while the onboarding chat (first 쪼개기)
                        // is not yet completed — the app renders the un-dismissable onboarding
                        // chat sheet over home until it is (#131).
                        LoginGate(onboarding = { OnboardingNameRoute() }) { pending ->
                            UntangleApp(onboardingChatPending = pending)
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
 * callback (e.g. [todoEntry]) and emit messages through it. **Documented exception (#134):**
 * the Chat overlay sheet lives in its own window, which draws over this host, so [ChatSheet]
 * hosts its own snackbar internally and takes no message callback.
 * TODO 네트워크 모니터 통해서 사용자 오프라인 온라인 체크하기 -> AI 기능
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalComposeUiApi::class)
@Composable
private fun UntangleApp(onboardingChatPending: Boolean) {
    val navigator = rememberNavigator()
    val snackbarHostState = remember { SnackbarHostState() }

    // 온보딩 챗 강제 시트: 완료 플래그는 이제 **시트 진입 시점**에 선다(#152) — pending만으로
    // 렌더하면 대화 도중 시트가 사라지므로, 한 번 열리면 [홈으로 가기]까지 잡아두는 래치가 필요하다.
    // plain remember(≠rememberSaveable)는 이제 정책 그 자체다: 프로세스가 죽으면 래치가 사라지고
    // 플래그는 이미 true라 홈으로 간다 — 강제는 **최초 1회 세션**으로 소진된다(#131 → #152).
    var onboardingSheetHeldOpen by remember { mutableStateOf(false) }
    LaunchedEffect(onboardingChatPending) {
        if (onboardingChatPending) onboardingSheetHeldOpen = true
    }
    val showOnboardingChat = onboardingChatPending || onboardingSheetHeldOpen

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

    // Revisit 게이트(#141): 새벽 4시 경계를 넘긴 첫 진입이고 지난 활동일 기록이 있으면, 앱 콘텐츠
    // 위에 어제 기록 화면을 덮는다. feature:todo가 화면과 판정을 소유하고 app은 슬롯만 주입한다
    // (feature↛feature — LoginGate와 같은 형상). navigator/백스택은 건드리지 않으므로
    // navigation-conventions 불변식은 그대로다.
    //
    // 온보딩 챗이 강제로 떠 있는 동안은 끈다: 신규 유저는 지난 기록이 없어 어차피 Skip이지만,
    // 두 강제 표면이 겹칠 여지 자체를 없앤다.
    RevisitHost(
        enabled = !showOnboardingChat,
        onNavigate = navigator::navigate,
    ) { revisitCovering ->
        // 오늘 할 일이 0개면 홈이 스스로 챗을 띄운다 (#148). 앱만 아는 세 가지 이유로 잠근다:
        //  ① 온보딩 챗이 강제로 떠 있는 동안 ② 회고가 화면을 덮고 있는 동안(회고 CTA가 직접
        //  챗을 연다 — 겹치면 서로의 진입을 덮어쓴다) ③ 챗 오버레이가 이미 열려 있을 때(회고
        //  CTA가 막 띄운 BRAIN_DUMP를 인자 없는 자동 오픈이 갈아치우는 경합 방지).
        // 값이 아니라 State로 넘기는 이유는 todoEntry의 KDoc 참조(Nav3 엔트리 캡처 staleness).
        val autoOpenChatEnabled = rememberUpdatedState(
            !showOnboardingChat && !revisitCovering && navigator.state.chatOverlay == null,
        )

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
                            autoOpenChatEnabled = autoOpenChatEnabled,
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
    }

    if (showOnboardingChat) {
        // 온보딩 챗 강제 시트(#131): navigator/chatOverlay를 거치지 않고 app 레벨에서 무조건
        // 렌더한다(Navigator/NavigationState 불변식 보존 — 오버레이 상태 모델 무수정). 첫
        // 쪼개기 완료 전까지 스크림 탭·스와이프 다운·백 프레스를 전부 차단하고, 완료 후
        // [홈으로 가기] 탭 시 ChatSheet이 내부적으로 onDismiss를 호출할 때만 닫힌다.
        val onboardingSheetState = rememberModalBottomSheetState(
            skipPartiallyExpanded = true,
            // 2차 방어: 제스처를 껐어도 어떤 경로로든 Hidden 전이가 시도되면 거부한다.
            confirmValueChange = { it != SheetValue.Hidden },
        )
        // 3차 방어(스턱 방지): 그럼에도 Hidden으로 안착하면 시트가 화면에서 사라진 채
        // 온보딩이 미완으로 남아 사용자가 갇힌다 → 다시 띄운다. 등장 전 초기 Hidden은
        // dropWhile로 건너뛰고, [홈으로 가기]로 닫는 정상 경로는 이 분기 자체가
        // 컴포지션에서 빠지면서 effect가 취소되므로 영향받지 않는다.
        LaunchedEffect(onboardingSheetState) {
            snapshotFlow { onboardingSheetState.currentValue }
                .dropWhile { it == SheetValue.Hidden }
                .collect { if (it == SheetValue.Hidden) onboardingSheetState.show() }
        }
        UntangleBottomSheet(
            onDismissRequest = {}, // 스크림 탭 무시
            // The sheet renders in its own window, so the main-window root's
            // testTagsAsResourceId flag does not reach it — set it again on the sheet
            // root together with the benchmark tag [TEA-252].
            modifier = Modifier
                .semantics { testTagsAsResourceId = true }
                .testTag(CHAT_SHEET_TEST_TAG),
            sheetState = onboardingSheetState,
            // Full-bleed: ChatScreen owns its own header / list / input-strip padding.
            contentPadding = PaddingValues(0.dp),
            properties = ModalBottomSheetProperties(shouldDismissOnBackPress = false), // 백 프레스 차단
            // 1차(주) 방어: 드래그 입력 자체를 붙이지 않는다 — confirmValueChange는 최종 상태만
            // 거부해 제스처는 살아 있었고, 실기기에서 시트가 내려갔다.
            sheetGesturesEnabled = false,
        ) {
            // Overlay page attribution: while the sheet is up, jank belongs to the
            // onboarding chat.
            TrackPageJank(pageName = "OnboardingChat")
            // Chat hosts its own snackbar (#134): the sheet renders in a separate window, so the
            // app-owned SnackbarHost is drawn behind it and would never be seen. Every other
            // feature still hoists notices through onShowSnackbar.
            ChatSheet(
                itemId = null,
                onboarding = true,
                onDismiss = { onboardingSheetHeldOpen = false },
            )
        }
    } else {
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
                // Chat hosts its own snackbar (#134): the sheet renders in a separate window, so
                // the app-owned SnackbarHost is drawn behind it and would never be seen. Every
                // other feature still hoists notices through onShowSnackbar.
                ChatSheet(
                    itemId = chat.itemId,
                    // 진입 모드(#141): Revisit의 [오늘 할 일 정하기]는 BRAIN_DUMP를 실어 보내
                    // 모드 칩 화면 대신 생각 쏟아내기로 바로 시작한다. 기존 진입(FAB·쪼개기
                    // 컨텍스트)은 null이라 동작이 그대로다.
                    startMode = chat.startMode,
                    onDismiss = navigator::dismissChat,
                )
            }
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
