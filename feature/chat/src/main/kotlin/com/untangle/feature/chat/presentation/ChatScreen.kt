package com.untangle.feature.chat.presentation

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp

/**
 * Stateless chat screen. Renders purely from [state] (+ the opened [itemId]) and
 * forwards user input via [onIntent]. Product UI is intentionally minimal — it just
 * proves the MVI loop renders inside the sheet and the close button round-trips
 * through the ViewModel. Stays `internal` (vertical slice).
 */
@Composable
internal fun ChatScreen(
    state: ChatState,
    onIntent: (ChatIntent) -> Unit,
    itemId: String? = null,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Text(text = if (state.isLoading) "AI 채팅…" else "AI 채팅")
        Text(text = if (itemId == null) "새 대화" else "항목: $itemId")
        Button(onClick = { onIntent(ChatIntent.CloseClicked) }) {
            Text(text = "닫기")
        }
    }
}
