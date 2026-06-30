package com.untangle.feature.inbox.presentation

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
 * Stateless inbox (archive) screen. Renders purely from [state] and forwards user
 * input via [onIntent] — it owns no state and no navigation. The "AI 채팅" button
 * opens the app-owned chat overlay sheet via the hoisted router. Product UI is
 * otherwise intentionally minimal. Stays `internal` (vertical slice).
 */
@Composable
internal fun InboxScreen(
    state: InboxState,
    onIntent: (InboxIntent) -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier
            .fillMaxSize()
            .padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(16.dp, Alignment.CenterVertically),
    ) {
        Text(text = if (state.isLoading) "보관함…" else "보관함")
        Button(onClick = { onIntent(InboxIntent.OpenChatClicked) }) {
            Text(text = "AI 채팅")
        }
    }
}
