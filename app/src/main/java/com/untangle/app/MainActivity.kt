package com.untangle.app

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.metrics.performance.JankStats
import androidx.navigation3.runtime.entryProvider
import androidx.navigation3.ui.NavDisplay
import com.untangle.core.designsystem.theme.UntangleTheme
import com.untangle.core.navigation.Navigator
import com.untangle.core.navigation.rememberNavigator
import com.untangle.feature.chat.ChatSheet
import com.untangle.feature.inbox.inboxEntry
import com.untangle.feature.todo.todoEntry
import dagger.hilt.android.AndroidEntryPoint
import javax.inject.Inject

@AndroidEntryPoint
class MainActivity : ComponentActivity() {

    /**
     * Lazily created so the JankStats instance (and its window listener) is only built
     * when first used in [onResume], not at injection time.
     */
    @Inject
    lateinit var lazyStats: dagger.Lazy<JankStats>

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            UntangleTheme {
                Surface(modifier = Modifier.fillMaxSize()) {
                    UntangleApp()
                }
            }
        }
    }

    override fun onResume() {
        super.onResume()
        // Only track frames while the Activity is visible.
        lazyStats.get().isTrackingEnabled = true
    }

    override fun onPause() {
        super.onPause()
        lazyStats.get().isTrackingEnabled = false
    }
}

/**
 * Single integration point for the whole app. **One-tab navigation** — no bottom bar,
 * no multiple back stacks. All navigation state and verbs live in core:navigation's
 * [Navigator] (obtained via [rememberNavigator]); the app shell only *renders* what the
 * navigator exposes — a [NavDisplay] over the shared back stack (home = Todo,
 * destinations = Todo / Inbox) plus a [ModalBottomSheet] for the Chat overlay.
 *
 * Each feature receives the neutral `navigator::navigate` callback and emits only
 * core:navigation `NavKey`s. The [Navigator] is the single place that knows Chat is an
 * overlay rather than a back-stack destination (feature:chat supplies the sheet
 * *content* via [ChatSheet], not a NavDisplay entry). Features stay isolated and never
 * reference each other.
 * TODO 네트워크 모니터 통해서 사용자 오프라인 온라인 체크하기 -> AI 기능
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun UntangleApp() {
    val navigator = rememberNavigator()

    NavDisplay(
        backStack = navigator.state.backStack,
        entryProvider = entryProvider {
            todoEntry(onNavigate = navigator::navigate)
            inboxEntry(onNavigate = navigator::navigate)
        },
    )

    if (navigator.state.isChatVisible) {
        ModalBottomSheet(onDismissRequest = navigator::dismissChat) {
            ChatSheet(
                itemId = navigator.state.chatItemId,
                onDismiss = navigator::dismissChat,
            )
        }
    }
}
