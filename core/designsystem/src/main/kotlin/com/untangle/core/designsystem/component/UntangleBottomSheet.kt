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
import androidx.compose.material3.ModalBottomSheetProperties
import androidx.compose.material3.SheetState
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.dp
import com.untangle.core.designsystem.theme.UntangleTheme

/**
 * Themed [ModalBottomSheet] wrapper: white surface, rounded top corners, scrim, and
 * the 48x6 pill handle. Content is laid out in a [ColumnScope] with [contentPadding].
 *
 * The default [sheetState] uses `skipPartiallyExpanded = true`: sheets taller than half
 * the screen expand fully on open — the half-height partial detent would cut off the
 * lower content until the user drags the sheet up. Callers needing the partial detent
 * pass their own state.
 *
 * Feature owns the sheet's visibility (renders this only when open) and dismissal.
 *
 * @param contentPadding padding around the [content] column. Defaults to 22dp sides /
 * 30dp bottom for compact option sheets; pass `PaddingValues(0.dp)` for full-bleed
 * content that owns its own insets (e.g. the Chat overlay).
 * @param properties 시트 동작 속성(기본값 불변) — 강제 시트가 백 프레스 dismiss를 차단할 때 쓰는 시임.
 * @param sheetGesturesEnabled `false`면 스와이프 입력 자체가 붙지 않는다 — 닫을 수 없어야
 * 하는 강제 시트용. `confirmValueChange`로 Hidden을 거부하는 방식은 최종 상태만 막고 드래그
 * 제스처는 살아 있어(실기기에서 내려감) 확실한 차단이 되지 않는다.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun UntangleBottomSheet(
    onDismissRequest: () -> Unit,
    modifier: Modifier = Modifier,
    sheetState: SheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
    contentPadding: PaddingValues = PaddingValues(start = 22.dp, end = 22.dp, bottom = 30.dp),
    properties: ModalBottomSheetProperties = ModalBottomSheetProperties(),
    sheetGesturesEnabled: Boolean = true,
    content: @Composable ColumnScope.() -> Unit,
) {
    ModalBottomSheet(
        onDismissRequest = onDismissRequest,
        modifier = modifier,
        sheetState = sheetState,
        sheetGesturesEnabled = sheetGesturesEnabled,
        properties = properties,
        shape = UntangleTheme.shapes.sheet,
        containerColor = UntangleTheme.colors.background.basic,
        contentColor = UntangleTheme.colors.label.strong,
        scrimColor = UntangleTheme.colors.scrim,
        dragHandle = { UntangleSheetHandle() },
    ) {
        Column(
            modifier = Modifier.padding(contentPadding),
            content = content,
        )
    }
}

/** The 48x6 rounded pill drag handle. */
@Composable
private fun UntangleSheetHandle() {
    Box(
        modifier = Modifier
            .padding(vertical = 10.dp)
            .clip(UntangleTheme.shapes.pill)
            .background(UntangleTheme.colors.label.assistive)
            .size(width = UntangleTheme.dimens.handleWidth, height = UntangleTheme.dimens.handleHeight),
    )
}
