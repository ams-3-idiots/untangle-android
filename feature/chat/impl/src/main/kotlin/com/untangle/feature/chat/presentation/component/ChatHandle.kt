package com.untangle.feature.chat.presentation.component

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.untangle.core.designsystem.theme.UntangleTheme

@Composable
internal fun ChatHandle() {
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = UntangleTheme.dimens.space3),
    ) {
        Box(
            modifier = Modifier
                .size(width = UntangleTheme.dimens.space12, height = HANDLE_HEIGHT)
                .clip(UntangleTheme.shapes.pill)
                .background(UntangleTheme.colors.label.assistive),
        )
    }
}

private val HANDLE_HEIGHT = 6.dp

@Preview
@Composable
private fun ChatHandlePreview() {
    UntangleTheme { ChatHandle() }
}
