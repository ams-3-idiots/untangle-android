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
 * Themed [ModalBottomSheet] wrapper (DESIGN-SPEC(TEA-293) §5): white surface, 32dp
 * top corners, scrim, and the 48x6 pill handle in `label.assistive`. Content is laid out
 * in a [ColumnScope] with [contentPadding].
 *
 * The default [sheetState] uses `skipPartiallyExpanded = true`: sheets whose content is
 * taller than half the screen (e.g. the 할 일 수정 sheet) expand fully on open instead of
 * resting at the half-height partial detent — which otherwise cuts off the lower content
 * until the user drags the sheet up. Callers needing the partial detent pass their own state.
 *
 * Feature owns the sheet's visibility (renders this only when open) and dismissal.
 *
 * @param contentPadding padding around the [content] column. Defaults to the spec's
 * side/bottom inset (22dp sides, 30dp bottom) for compact option sheets; pass
 * `PaddingValues(0.dp)` for full-bleed content that owns its own insets (e.g. the Chat
 * overlay's edge-to-edge transcript + input strip).
 * @param properties 시트 동작 속성(기본값 불변) — 온보딩 강제 시트가 백 프레스 dismiss를
 * 차단할 때 쓰는 시임(#131).
 * @param sheetGesturesEnabled 시트 드래그 제스처 허용 여부(기본 true = 기존 동작). `false`면
 * 스와이프 입력 자체가 붙지 않는다 — 온보딩 강제 시트처럼 **닫을 수 없어야** 하는 시트용(#131).
 * `sheetState`의 `confirmValueChange`로 Hidden을 거부하는 방식은 최종 상태만 막고 드래그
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

/** The 48x6 rounded pill drag handle (DESIGN-SPEC(TEA-293) §5). */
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
