package com.untangle.core.designsystem.component

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.SheetState
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import com.untangle.core.designsystem.theme.UntangleTheme

private val SHEET_HANDLE_HEIGHT = 6.dp

/**
 * 기본 [sheetState]가 `skipPartiallyExpanded = true`인 이유: 화면 절반보다 긴 시트가 부분
 * 확장 지점에 멈추면 아래 콘텐츠가 잘린 채 열린다. 부분 detent가 필요한 호출부만 자기 상태를 넘긴다.
 *
 * @param showDragHandle `false`면 핸들 자리까지 사라진다 — 그 여백이 필요하면 [contentPadding]의
 * top으로 준다.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun UntangleBottomSheet(
    onDismissRequest: () -> Unit,
    modifier: Modifier = Modifier,
    sheetState: SheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
    contentPadding: PaddingValues = PaddingValues(
        start = UntangleTheme.dimens.space5,
        end = UntangleTheme.dimens.space5,
        bottom = UntangleTheme.dimens.space7,
    ),
    showDragHandle: Boolean = true,
    scrimColor: Color = UntangleTheme.colors.scrim,
    content: @Composable ColumnScope.() -> Unit,
) {
    ModalBottomSheet(
        onDismissRequest = onDismissRequest,
        modifier = modifier,
        sheetState = sheetState,
        shape = UntangleTheme.shapes.sheet,
        containerColor = UntangleTheme.colors.background.basic,
        contentColor = UntangleTheme.colors.label.strong,
        scrimColor = scrimColor,
        dragHandle = if (showDragHandle) ({ UntangleSheetHandle() }) else null,
    ) {
        Column(
            modifier = Modifier.padding(contentPadding),
            content = content,
        )
    }
}

@Composable
private fun UntangleSheetHandle() {
    Box(
        modifier = Modifier
            .padding(vertical = UntangleTheme.dimens.space3)
            .clip(UntangleTheme.shapes.pill)
            .background(UntangleTheme.colors.label.assistive)
            .size(width = UntangleTheme.dimens.space12, height = SHEET_HANDLE_HEIGHT),
    )
}
