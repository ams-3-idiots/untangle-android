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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.metrics.performance.JankStats
import androidx.navigation3.runtime.NavKey
import androidx.navigation3.runtime.entryProvider
import androidx.navigation3.runtime.rememberNavBackStack
import androidx.navigation3.ui.NavDisplay
import com.untangle.core.designsystem.theme.UntangleTheme
import com.untangle.core.navigation.ChatRoute
import com.untangle.core.navigation.TodoRoute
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
 * no multiple back stacks. The app owns the Nav3 back stack (home = [TodoRoute];
 * destinations = Todo / Inbox) and aggregates each feature's entry-provider helper.
 *
 * The unified `onNavigate: (NavKey) -> Unit` callback is hoisted to every feature; the
 * **app router** is the only place that knows ChatRoute is an overlay rather than a
 * destination: a [ChatRoute] opens an app-owned [ModalBottomSheet] (feature:chat
 * supplies the sheet *content* via [ChatSheet], not a NavDisplay entry), while every
 * other key is pushed onto the back stack. Features stay isolated and only emit
 * neutral core:navigation [NavKey]s.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun UntangleApp() {
    val backStack = rememberNavBackStack(TodoRoute)

    var showChat by rememberSaveable { mutableStateOf(false) }
    var chatItemId by rememberSaveable { mutableStateOf<String?>(null) }

    val onNavigate: (NavKey) -> Unit = { key ->
        when (key) {
            is ChatRoute -> {
                chatItemId = key.itemId
                showChat = true
            }

            else -> backStack.add(key)
        }
    }

    NavDisplay(
        backStack = backStack,
        entryProvider = entryProvider {
            todoEntry(onNavigate = onNavigate)
            inboxEntry(onNavigate = onNavigate)
        },
    )

    if (showChat) {
        ModalBottomSheet(onDismissRequest = { showChat = false }) {
            ChatSheet(
                itemId = chatItemId,
                onDismiss = { showChat = false },
            )
        }
    }
}
