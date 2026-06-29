package com.untangle.feature.todo.presentation

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier

/**
 * Stateless todo screen. Renders purely from [state] and forwards user input via
 * [onIntent]. Product UI is intentionally empty. Stays `internal` (vertical slice).
 */
@Composable
internal fun TodoScreen(
    state: TodoState,
    onIntent: (TodoIntent) -> Unit,
    modifier: Modifier = Modifier,
) {
    Box(
        modifier = modifier
            .fillMaxSize()
            .clickable { onIntent(TodoIntent.OpenInboxClicked) },
        contentAlignment = Alignment.Center,
    ) {
        Text(text = if (state.isLoading) "Todo…" else "Todo")
    }
}
