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
 * 기본 [sheetState]가 `skipPartiallyExpanded = true`인 이유: 화면 절반보다 긴 시트가 부분
 * 확장 지점에 멈추면 아래 콘텐츠가 잘린 채 열린다. 부분 detent가 필요한 호출부만 자기 상태를 넘긴다.
 *
 * @param showDragHandle `false`면 핸들 자리까지 사라진다 — 그 여백이 필요하면 [contentPadding]의
 * top으로 준다.
 * @param sheetGesturesEnabled `false`면 스와이프 입력 자체가 붙지 않는다 — 닫을 수 없어야 하는
 * 강제 시트용. `confirmValueChange`로 Hidden을 거부하는 방식은 최종 상태만 막고 드래그 제스처는
 * 살아 있어(실기기에서 내려감) 확실한 차단이 되지 않는다.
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
    showDragHandle: Boolean = true,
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
            .padding(vertical = 10.dp)
            .clip(UntangleTheme.shapes.pill)
            .background(UntangleTheme.colors.label.assistive)
            .size(width = UntangleTheme.dimens.handleWidth, height = UntangleTheme.dimens.handleHeight),
    )
}
