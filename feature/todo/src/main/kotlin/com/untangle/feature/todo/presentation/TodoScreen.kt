package com.untangle.feature.todo.presentation

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp

/**
 * Stateless todo (home) screen. Renders purely from [state] and forwards user input
 * via [onIntent]. The two placeholder buttons demo the one-tab router: "보관함"
 * pushes [com.untangle.core.navigation.InboxRoute] onto the back stack, "AI 채팅"
 * opens the app-owned chat overlay sheet. Stays `internal` (vertical slice).
 */
@Composable
internal fun TodoScreen(
    state: TodoState,
    onIntent: (TodoIntent) -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier
            .fillMaxSize()
            .padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(16.dp, Alignment.CenterVertically),
    ) {
        Text(text = if (state.isLoading) "할일…" else "할일")
        Button(onClick = { onIntent(TodoIntent.OpenInboxClicked) }) {
            Text(text = "보관함")
        }
        Button(onClick = { onIntent(TodoIntent.OpenChatClicked) }) {
            Text(text = "AI 채팅")
        }
    }
}
