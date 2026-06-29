package com.untangle.app

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.navigation3.runtime.entryProvider
import androidx.navigation3.runtime.rememberNavBackStack
import androidx.navigation3.ui.NavDisplay
import com.untangle.core.designsystem.theme.UntangleTheme
import com.untangle.core.navigation.InboxRoute
import com.untangle.feature.chat.chatEntry
import com.untangle.feature.inbox.inboxEntry
import com.untangle.feature.todo.todoEntry
import dagger.hilt.android.AndroidEntryPoint

@AndroidEntryPoint
class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            UntangleTheme {
                Surface(modifier = Modifier.fillMaxSize()) {
                    UntangleNavDisplay()
                }
            }
        }
    }
}

/**
 * Single integration point for the whole app. The app owns the back stack (Nav3
 * state) and aggregates every feature's entry-provider helper; each feature stays
 * isolated and only emits neutral core:navigation [androidx.navigation3.runtime.NavKey]s
 * back through its `onNavigate` callback.
 */
@Composable
private fun UntangleNavDisplay() {
    val backStack = rememberNavBackStack(InboxRoute)
    NavDisplay(
        backStack = backStack,
        entryProvider = entryProvider {
            inboxEntry(onNavigate = { backStack.add(it) })
            chatEntry(onNavigate = { backStack.add(it) })
            todoEntry(onNavigate = { backStack.add(it) })
        },
    )
}
