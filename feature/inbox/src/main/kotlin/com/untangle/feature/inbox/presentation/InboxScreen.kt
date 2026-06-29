package com.untangle.feature.inbox.presentation

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier

/**
 * Stateless inbox screen. Renders purely from [state] and forwards user input via
 * [onIntent] — it owns no state and no navigation. Product UI is intentionally
 * empty (this just proves the MVI loop renders and a click round-trips through the
 * ViewModel). Stays `internal` (vertical slice).
 */
@Composable
internal fun InboxScreen(
    state: InboxState,
    onIntent: (InboxIntent) -> Unit,
    modifier: Modifier = Modifier,
) {
    Box(
        modifier = modifier
            .fillMaxSize()
            .clickable { onIntent(InboxIntent.OpenChatClicked) },
        contentAlignment = Alignment.Center,
    ) {
        Text(text = if (state.isLoading) "Inbox…" else "Inbox")
    }
}
