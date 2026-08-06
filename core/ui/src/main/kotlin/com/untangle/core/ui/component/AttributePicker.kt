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
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.untangle.core.designsystem.component.pressScaleClickable
import com.untangle.core.designsystem.icon.UntangleIcons
import com.untangle.core.designsystem.theme.UntangleTheme
import com.untangle.core.ui.R

/*
 * Shared attribute picker chips + dropdown — 어떤 **feature** 도메인 타입도 참조하지
 * 않는다(걸리는 시간 = `Int?` 분 / 메모 토글 = `Boolean` / dropdown은 제네릭 `T`).
 * 우선순위 chip은 없다 — 우선순위 UI는 은퇴, 편집 경로만 끊겼다(저장 계약 불변;
 * 정본: core/ui/CLAUDE.md).
 *
 * 정합 정본: Figma [Component] Btn — Btn/Time `182:12050` · Btn/Memo `196:16119`,
 * [Component] Window `180:10727`.
 */

/** One [사진4]-dropdown option: a value, its label, a leading glyph, and an optional glyph tint. */
class PickerOption<T>(
    val value: T,
    val label: String,
    val icon: ImageVector,
    val iconTint: Color? = null,
)

/**
 * Shared picker/attribute chip surface (Figma Btn/Time `182:12050`): a `20dp icon +
 * label` pill, every colour hoisted so each state is a pure token choice. Private:
 * only this file's chips render through it. Composed from designsystem tokens (not the
 * UntangleChip atom) because the atom's fixed style enum can't express the per-state
 * fills without an atom API change.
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

/**
 * The Window/Basic dropdown (Figma [Component] Window `180:10727`): a white,
 * `card`-rounded [DropdownMenu], anchored by the [Box] the caller wraps around its
 * picker chip. Generic + domain-free — any option type [T]. A trailing ✓ marks the
 * current selection (an affordance the static component sheet omits but the live menu needs).
 */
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
    val selectedCd = stringResource(R.string.ui_dropdown_cd_selected)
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
                            contentDescription = selectedCd,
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

/**
 * 걸리는 시간 picker chip (도메인-free — `Int?` 분 기반; Figma Btn/Time Disable/Active):
 * tapping opens the Window dropdown (+ 없음 to clear). When [reflectValue] and a value
 * is set the chip takes the Active look ("N분"); otherwise the neutral "걸리는 시간" look.
 */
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
                label = stringResource(R.string.ui_estimate_chip_label),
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
            } + PickerOption<Int?>(null, stringResource(R.string.ui_estimate_option_none), clock),
            selected = minutes,
            onSelect = onSelect,
            onDismiss = { open = false },
        )
    }
}

/**
 * 메모 토글 chip (Figma Btn/Memo `196:16119` Disable/Active) — the sibling private
 * [AttributeChip]으로 조합해 Time picker chip과 상태 룩을 맞춘다. Label은 항상 "메모".
 *
 * @param onClick invoked on tap (opens/focuses the memo field at the call site).
 */
@Composable
fun MemoToggleChip(
    hasMemo: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = UntangleTheme.colors
    if (hasMemo) {
        AttributeChip(
            label = stringResource(R.string.ui_memo_chip_label),
            icon = UntangleIcons.Memo,
            onClick = onClick,
            modifier = modifier,
            background = colors.background.lightViolet,
            contentColor = colors.primary.normal,
            textStyle = UntangleTheme.typography.label2,
        )
    } else {
        AttributeChip(
            label = stringResource(R.string.ui_memo_chip_label),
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

/**
 * 예상 시간 표기의 **정본** — 분을 사람이 읽는 라벨로 옮기는 앱 전체의 단일 구현.
 * `h = 분/60` · `r = 분%60` → 둘 다 있으면 "N시간 M분", 시간만 있으면 "N시간", 그 외 "M분"
 * (90 → "1시간 30분" · 120 → "2시간" · 45 → "45분").
 *
 * 문구가 리소스라 `@Composable`이다 — 호출부는 composition 안이어야 한다.
 */
@Composable
fun estimateLabel(minutes: Int): String {
    val hours = minutes / 60
    val rest = minutes % 60
    return when {
        hours > 0 && rest > 0 -> stringResource(R.string.ui_duration_hours_minutes, hours, rest)
        hours > 0 -> stringResource(R.string.ui_duration_hours, hours)
        else -> stringResource(R.string.ui_duration_minutes, minutes)
    }
}

/** 걸리는 시간 preset minutes (dropdown) — labels derived via [estimateLabel] (single source). */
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
