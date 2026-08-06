package com.untangle.core.ui.component

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.untangle.core.designsystem.component.UntangleBottomSheet
import com.untangle.core.designsystem.component.UntangleButton
import com.untangle.core.designsystem.component.UntangleButtonRole
import com.untangle.core.designsystem.component.UntangleButtonSize
import com.untangle.core.designsystem.component.UntangleButtonStyle
import com.untangle.core.designsystem.component.UntangleTextField
import com.untangle.core.designsystem.component.pressScaleClickable
import com.untangle.core.designsystem.theme.UntangleTheme
import com.untangle.core.ui.R

/**
 * 도메인-free 신고/피드백 모달 — [UntangleBottomSheet] 셸의 공유 stateful 컴포넌트.
 * 렌더 순서: [title] → 유형 드롭다운(**선택 필수** = 제출 게이트) → 멀티라인 세부 입력
 * (선택) → [notice] 캡션 → [취소]/[제출].
 *
 * **stateful 층**: 유형 선택(index)·세부 draft·드롭다운 open은 내부 소유(`rememberSaveable`
 * — 프로세스 데스 생존), 제출 시에만 [onSubmit]으로 방출. **가시성/제출 후 dismiss는
 * 호출부 소관** — 이 컴포넌트는 [onSubmit] 호출만 하고 스스로 닫지 않는다. 어떤 feature
 * 도메인 타입도 참조하지 않는다.
 *
 * @param typeOptions 유형 드롭다운 항목; 선택 결과는 이 리스트의 인덱스로 방출된다.
 * @param onSubmit `typeIndex` = 선택된 [typeOptions] 인덱스, `detailText` = 세부 입력
 * (공백뿐이면 `null`).
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun UntangleReportSheet(
    title: String,
    typeOptions: List<String>,
    notice: String,
    onSubmit: (typeIndex: Int, detailText: String?) -> Unit,
    onDismissRequest: () -> Unit,
    modifier: Modifier = Modifier,
) {
    UntangleBottomSheet(onDismissRequest = onDismissRequest, modifier = modifier) {
        ReportSheetContent(
            title = title,
            typeOptions = typeOptions,
            notice = notice,
            onSubmit = onSubmit,
            onCancel = onDismissRequest,
        )
    }
}

/**
 * Body + internal draft state, separated from the sheet shell so a static @Preview can
 * render it inline (a ModalBottomSheet does not render in the preview pane).
 */
@Composable
private fun ReportSheetContent(
    title: String,
    typeOptions: List<String>,
    notice: String,
    onSubmit: (typeIndex: Int, detailText: String?) -> Unit,
    onCancel: () -> Unit,
) {
    val colors = UntangleTheme.colors
    val dimens = UntangleTheme.dimens
    val typography = UntangleTheme.typography

    // rememberSaveable keeps the in-progress report across rotation/process death.
    var selectedType by rememberSaveable { mutableStateOf<Int?>(null) }
    var detail by rememberSaveable { mutableStateOf("") }
    var menuOpen by remember { mutableStateOf(false) }
    val canSubmit = selectedType != null

    Column(modifier = Modifier.fillMaxWidth().imePadding()) {
        // 1. Title.
        Text(text = title, style = typography.title2, color = colors.label.strong)
        Spacer(Modifier.height(dimens.space4))

        // 2. Type field label + required dropdown.
        Text(
            text = stringResource(R.string.ui_report_sheet_type_label),
            style = typography.subtitle2,
            color = colors.label.strong,
        )
        Spacer(Modifier.height(dimens.space2))
        Box(modifier = Modifier.fillMaxWidth()) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(UntangleTheme.shapes.lg)
                    .background(colors.background.darkgray)
                    .pressScaleClickable(onClick = { menuOpen = true })
                    .padding(horizontal = dimens.space5, vertical = dimens.space3),
            ) {
                Text(
                    text = selectedType?.let { typeOptions[it] }
                        ?: stringResource(R.string.ui_report_sheet_type_placeholder),
                    style = typography.body2,
                    color = if (canSubmit) colors.label.strong else colors.label.neutral,
                    modifier = Modifier.weight(1f),
                )
                Icon(
                    imageVector = Icons.Filled.ArrowDropDown,
                    contentDescription = null,
                    tint = colors.label.neutral,
                )
            }
            AttributeDropdownMenu(
                expanded = menuOpen,
                options = typeOptions.mapIndexed { index, label ->
                    PickerOption(
                        value = index,
                        label = label,
                        icon = Icons.Outlined.ErrorOutline,
                        iconTint = colors.label.neutral,
                    )
                },
                selected = selectedType,
                onSelect = { selectedType = it },
                onDismiss = { menuOpen = false },
            )
        }
        Spacer(Modifier.height(dimens.space4))

        // 3. Multiline detail (optional) — min height gives a ~5-line textarea affordance
        // (no dimens slot for this one-off).
        UntangleTextField(
            value = detail,
            onValueChange = { detail = it },
            placeholder = stringResource(R.string.ui_report_sheet_detail_placeholder),
            shape = UntangleTheme.shapes.lg,
            singleLine = false,
            modifier = Modifier.fillMaxWidth().heightIn(min = 120.dp),
        )
        Spacer(Modifier.height(dimens.space3))

        // 4. Notice caption.
        Text(text = notice, style = typography.caption1, color = colors.label.neutral)
        Spacer(Modifier.height(dimens.space5))

        // 5. [취소] / [제출]. 제출은 유형 선택 시에만 enabled; 공백 세부는 null로 방출.
        Row(horizontalArrangement = Arrangement.spacedBy(dimens.space2)) {
            UntangleButton(
                text = stringResource(R.string.ui_report_sheet_cancel),
                onClick = onCancel,
                modifier = Modifier.weight(1f),
                style = UntangleButtonStyle.Solid,
                role = UntangleButtonRole.Assistive,
                size = UntangleButtonSize.Medium,
            )
            UntangleButton(
                text = stringResource(R.string.ui_report_sheet_submit),
                onClick = { selectedType?.let { onSubmit(it, detail.trim().ifBlank { null }) } },
                modifier = Modifier.weight(1f),
                role = UntangleButtonRole.Primary,
                size = UntangleButtonSize.Medium,
                enabled = canSubmit,
            )
        }
    }
}

@Preview(showBackground = true)
@Composable
private fun UntangleReportSheetPreview() {
    UntangleTheme {
        Column(modifier = Modifier.padding(22.dp)) {
            ReportSheetContent(
                title = "응답 신고하기",
                typeOptions = listOf("유해하거나 안전하지 않음", "정확하지 않음", "도움이 되지 않음", "기타"),
                notice = "신고 내용은 서비스 품질 개선을 위해서만 사용됩니다.",
                onSubmit = { _, _ -> },
                onCancel = {},
            )
        }
    }
}
