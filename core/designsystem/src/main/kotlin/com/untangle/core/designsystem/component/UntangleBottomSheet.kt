package com.untangle.core.designsystem.component

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.SheetState
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.dp
import com.untangle.core.designsystem.theme.UntangleTheme

/**
 * Themed [ModalBottomSheet] wrapper (DESIGN-SPEC §2 options sheet): white surface,
 * 24dp top corners, warm scrim, and the 38x4 pill handle. Content is laid out in a
 * [ColumnScope] with the spec's side/bottom padding.
 *
 * Feature owns the sheet's visibility (renders this only when open) and dismissal.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun UntangleBottomSheet(
    onDismissRequest: () -> Unit,
    modifier: Modifier = Modifier,
    sheetState: SheetState = rememberModalBottomSheetState(),
    content: @Composable ColumnScope.() -> Unit,
) {
    ModalBottomSheet(
        onDismissRequest = onDismissRequest,
        modifier = modifier,
        sheetState = sheetState,
        shape = UntangleTheme.shapes.sheet,
        containerColor = UntangleTheme.colors.white,
        contentColor = UntangleTheme.colors.ink,
        scrimColor = UntangleTheme.colors.scrim,
        dragHandle = { UntangleSheetHandle() },
    ) {
        Column(
            modifier = Modifier
                .padding(horizontal = 22.dp)
                .padding(bottom = 30.dp),
            content = content,
        )
    }
}

/** The 38x4 rounded pill drag handle (DESIGN-SPEC §2). */
@Composable
private fun UntangleSheetHandle() {
    Box(
        modifier = Modifier
            .padding(vertical = 10.dp)
            .clip(UntangleTheme.shapes.pill)
            .background(UntangleTheme.colors.paperEdge)
            .size(width = UntangleTheme.dimens.handleWidth, height = UntangleTheme.dimens.handleHeight),
    )
}
