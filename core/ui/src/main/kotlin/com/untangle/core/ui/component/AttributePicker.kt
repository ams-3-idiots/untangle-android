package com.untangle.core.ui.component

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.untangle.core.designsystem.component.pressScaleClickable
import com.untangle.core.designsystem.icon.UntangleIcons
import com.untangle.core.designsystem.theme.UntangleTheme

// 정합 정본: Figma [Component] Btn/Time `182:12050` · Btn/Memo `196:16119` · Window `180:10727`.

class PickerOption<T>(
    val value: T,
    val label: String,
    val icon: ImageVector,
    val iconTint: Color? = null,
)

/**
 * `UntangleChip` 아톰이 아니라 토큰으로 직접 조합한다 — 아톰의 고정 style enum으로는 상태별
 * fill을 아톰 API 변경 없이 표현할 수 없다.
 */
@Composable
private fun AttributeChip(
    label: String,
    icon: ImageVector,
    onClick: () -> Unit,
    background: Color,
    contentColor: Color,
    textStyle: TextStyle,
    modifier: Modifier = Modifier,
    borderColor: Color? = null,
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(UntangleTheme.dimens.space1),
        modifier = modifier
            .pressScaleClickable(onClick = onClick)
            .clip(UntangleTheme.shapes.pill)
            .background(background)
            .then(
                if (borderColor != null) {
                    Modifier.border(UntangleTheme.dimens.hairline, borderColor, UntangleTheme.shapes.pill)
                } else {
                    Modifier
                },
            )
            .padding(horizontal = UntangleTheme.dimens.space3, vertical = 10.dp),
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = contentColor,
            modifier = Modifier.size(20.dp),
        )
        Text(text = label, color = contentColor, style = textStyle)
    }
}

/** 호출부가 picker chip을 감싼 [Box]가 앵커다. 후행 ✓(현재 선택)는 정본 시트에 없는 추가분. */
@Composable
fun <T> AttributeDropdownMenu(
    expanded: Boolean,
    options: List<PickerOption<T>>,
    selected: T?,
    onSelect: (T) -> Unit,
    onDismiss: () -> Unit,
) {
    val colors = UntangleTheme.colors
    val check = UntangleIcons.Check
    DropdownMenu(
        expanded = expanded,
        onDismissRequest = onDismiss,
        shape = UntangleTheme.shapes.card,
        containerColor = colors.background.basic,
        tonalElevation = 0.dp,
    ) {
        options.forEach { option ->
            DropdownMenuItem(
                text = { Text(option.label, style = UntangleTheme.typography.label2, color = colors.label.neutral) },
                leadingIcon = {
                    Icon(
                        imageVector = option.icon,
                        contentDescription = null,
                        tint = option.iconTint ?: colors.label.neutral,
                        modifier = Modifier.size(20.dp),
                    )
                },
                trailingIcon = {
                    if (option.value == selected) {
                        Icon(
                            imageVector = check,
                            contentDescription = "선택됨",
                            tint = colors.primary.normal,
                            modifier = Modifier.size(18.dp),
                        )
                    }
                },
                onClick = {
                    onSelect(option.value)
                    onDismiss()
                },
            )
        }
    }
}

@Composable
fun EstimatePickerChip(
    minutes: Int?,
    reflectValue: Boolean,
    onSelect: (Int?) -> Unit,
) {
    val colors = UntangleTheme.colors
    val clock = UntangleIcons.Time
    var open by remember { mutableStateOf(false) }
    Box {
        if (reflectValue && minutes != null) {
            AttributeChip(
                label = estimateLabel(minutes),
                icon = clock,
                onClick = { open = true },
                background = colors.background.gray,
                contentColor = colors.label.neutral,
                textStyle = UntangleTheme.typography.label1,
            )
        } else {
            AttributeChip(
                label = "걸리는 시간",
                icon = clock,
                onClick = { open = true },
                background = colors.background.basic,
                contentColor = colors.label.alternative,
                textStyle = UntangleTheme.typography.label2,
                borderColor = colors.line.light,
            )
        }
        AttributeDropdownMenu(
            expanded = open,
            options = ESTIMATE_PRESETS.map { m ->
                PickerOption<Int?>(m, estimateLabel(m), clock)
            } + PickerOption<Int?>(null, "없음", clock),
            selected = minutes,
            onSelect = onSelect,
            onDismiss = { open = false },
        )
    }
}

@Composable
fun MemoToggleChip(
    hasMemo: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = UntangleTheme.colors
    if (hasMemo) {
        AttributeChip(
            label = "메모",
            icon = UntangleIcons.Memo,
            onClick = onClick,
            modifier = modifier,
            background = colors.background.lightViolet,
            contentColor = colors.primary.normal,
            textStyle = UntangleTheme.typography.label2,
        )
    } else {
        AttributeChip(
            label = "메모",
            icon = UntangleIcons.Memo,
            onClick = onClick,
            modifier = modifier,
            background = colors.background.basic,
            contentColor = colors.label.alternative,
            textStyle = UntangleTheme.typography.label2,
            borderColor = colors.line.light,
        )
    }
}

fun estimateLabel(minutes: Int): String =
    if (minutes >= 60 && minutes % 60 == 0) "${minutes / 60}시간" else "${minutes}분"

val ESTIMATE_PRESETS: List<Int> = listOf(5, 15, 30, 60)

@Preview(showBackground = true)
@Composable
private fun AttributePickerChipsPreview() {
    UntangleTheme {
        Column(
            verticalArrangement = Arrangement.spacedBy(12.dp),
            modifier = Modifier.padding(16.dp),
        ) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                EstimatePickerChip(minutes = null, reflectValue = true, onSelect = {})
                EstimatePickerChip(minutes = 30, reflectValue = true, onSelect = {})
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                MemoToggleChip(hasMemo = false, onClick = {})
                MemoToggleChip(hasMemo = true, onClick = {})
            }
        }
    }
}
