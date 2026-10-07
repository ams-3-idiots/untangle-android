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
import androidx.compose.ui.text.input.TextFieldValue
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

private val REPORT_DETAIL_MIN_HEIGHT = 120.dp

/** 제출 후에도 스스로 닫지 않는다 — 가시성은 호출부 소관. */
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

/** 시트 셸에서 분리한 이유: `ModalBottomSheet`은 프리뷰 창에 렌더되지 않는다. */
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

    var selectedType by rememberSaveable { mutableStateOf<Int?>(null) }
    // 세부 입력의 IME 조합 범위는 이 시트가 든다 — 밖으로 나가는 값은 제출 시점의 평문뿐이다.
    var detail by rememberSaveable(stateSaver = TextFieldValue.Saver) { mutableStateOf(TextFieldValue()) }
    var menuOpen by remember { mutableStateOf(false) }
    val canSubmit = selectedType != null

    Column(modifier = Modifier.fillMaxWidth().imePadding()) {
        Text(text = title, style = typography.title2, color = colors.label.strong)
        Spacer(Modifier.height(dimens.space4))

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

        UntangleTextField(
            value = detail,
            onValueChange = { detail = it },
            placeholder = stringResource(R.string.ui_report_sheet_detail_placeholder),
            shape = UntangleTheme.shapes.lg,
            singleLine = false,
            modifier = Modifier.fillMaxWidth().heightIn(min = REPORT_DETAIL_MIN_HEIGHT),
        )
        Spacer(Modifier.height(dimens.space3))

        Text(text = notice, style = typography.caption1, color = colors.label.neutral)
        Spacer(Modifier.height(dimens.space5))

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
                onClick = { selectedType?.let { onSubmit(it, detail.text.trim().ifBlank { null }) } },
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
        Column(modifier = Modifier.padding(UntangleTheme.dimens.gutter)) {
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
