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
import com.untangle.core.common.model.Importance
import com.untangle.core.designsystem.component.pressScaleClickable
import com.untangle.core.designsystem.icon.UntangleIcons
import com.untangle.core.designsystem.theme.UntangleTheme

/*
 * Shared attribute picker chips + dropdown (core:ui, TEA-326 승격 [#84]).
 *
 * 값 타입: 우선순위 = `Importance`(core:common 공유 enum, #110) / 걸리는 시간 = `Int?`(분) /
 * `AttributeDropdownMenu`는 임의 제네릭 `T`. 어떤 **feature** 도메인 타입도 참조하지 않으며, 우선순위→색
 * 매핑은 같은 패키지 `priority(Importance)` 확장(PriorityColorMapping.kt)이 담당하므로 별도 브리지 없이
 * 피처가 자기 `Importance` 값을 그대로 넘긴다.
 *
 * 소비자: core:ui `UntangleDetailSheet`(chip row) + feature add/edit 시트(피처가 직접 조합).
 *
 * 정합 정본 (#98): Figma [Component] Btn — Btn/Priority `182:11618` · Btn/Time `182:12050` ·
 * Btn/Memo `196:16119`, [Component] Window `180:10727`.
 */

/** One [사진4]-dropdown option: a value, its label, a leading glyph, and an optional glyph tint. */
class PickerOption<T>(
    val value: T,
    val label: String,
    val icon: ImageVector,
    val iconTint: Color? = null,
)

/**
 * Shared picker/attribute chip surface (Figma [Component] Btn — Chip/Quick: Btn/Priority
 * `182:11618` · Btn/Time `182:12050`). A `20dp icon + label` pill (12/10 padding, `pill`
 * shape = the design's rounded-20 at chip height, 0.95 press-shrink). Every colour is
 * hoisted so each state — Disable resting (white + [line.light] hairline + muted content)
 * vs the tinted/active look (priority-coloured or Gray50 fill, no border) — is a pure
 * token choice. Private: only this file's picker chips (and the memo toggle) render through
 * it. Composed from designsystem tokens (not the UntangleChip atom) because the atom's fixed
 * style enum can't express the per-value priority tints / Gray50 active fill without an atom
 * API change.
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
 * The Window/Basic dropdown (Figma [Component] Window `180:10727`): a white, `card`-rounded
 * [DropdownMenu] whose rows are `20dp icon + label2/label.neutral` (Btn/Window `180:10615`).
 * Anchored by the [Box] the caller wraps around its picker chip. Generic + domain-free —
 * any option type [T]. A trailing ✓ marks the current selection (a selection affordance the
 * static component sheet omits but the live menu needs).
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

/**
 * 우선순위 picker chip (`Importance` 기반 — core:common 공유 enum #110; Figma Btn/Priority
 * Disable/High/Medium/Low): tapping opens the Window dropdown 높음/중간/낮음, each with its
 * priority-coloured flag. When [reflectValue] and a value is set the chip takes that level's
 * tint (`.light` fill + `.strong` flag/label — the High/Medium/Low states); otherwise it stays
 * the neutral "우선순위" Disable look (edit/detail sheet — the current value is the dropdown's ✓).
 * 색 매핑은 같은 패키지 `priority(Importance)` 확장(PriorityColorMapping.kt).
 */
@Composable
fun PriorityPickerChip(
    priority: Importance?,
    reflectValue: Boolean,
    onSelect: (Importance) -> Unit,
) {
    val colors = UntangleTheme.colors
    val flag = UntangleIcons.Flag
    var open by remember { mutableStateOf(false) }
    Box {
        if (reflectValue && priority != null) {
            val pc = colors.priority(priority)
            AttributeChip(
                label = priority.label,
                icon = flag,
                onClick = { open = true },
                background = pc.light,
                contentColor = pc.strong,
                textStyle = UntangleTheme.typography.label2,
            )
        } else {
            AttributeChip(
                label = "우선순위",
                icon = flag,
                onClick = { open = true },
                background = colors.background.basic,
                contentColor = colors.label.alternative,
                textStyle = UntangleTheme.typography.label2,
                borderColor = colors.line.light,
            )
        }
        AttributeDropdownMenu(
            expanded = open,
            options = Importance.entries.map { pl ->
                PickerOption(pl, pl.label, flag, colors.priority(pl).strong)
            },
            selected = priority,
            onSelect = onSelect,
            onDismiss = { open = false },
        )
    }
}

/**
 * 걸리는 시간 picker chip (도메인-free — `Int?` 분 기반; Figma Btn/Time Disable/Active): tapping opens
 * the Window dropdown 5분/15분/30분/1시간 (+ 없음 to clear). When [reflectValue] and a value is set
 * the chip takes the Active look (Gray50 fill + `label.neutral`/label1, "N분"); otherwise it stays
 * the neutral "걸리는 시간" Disable look (edit/detail sheet).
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

/**
 * 메모 토글 chip (도메인-free — `Boolean` 상태; Figma Btn/Memo `196:16119` Disable/Active). Composed
 * from the sibling private [AttributeChip] so its two states line up with the Priority/Time picker
 * chips: Disable(=no memo) is **identical** to their Disable resting look (white + [line.light]
 * hairline + muted content), and Active(=memo exists) keeps the violet tinted-fill/no-border pattern
 * of the sibling active states (`background.lightViolet` + `primary.normal`). Label is always "메모".
 *
 * @param hasMemo whether a memo is already attached (Active vs Disable look).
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

/** Human estimate label — 60의 배수는 "N시간", 그 외 "N분" (chip/dropdown). */
fun estimateLabel(minutes: Int): String =
    if (minutes >= 60 && minutes % 60 == 0) "${minutes / 60}시간" else "${minutes}분"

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
                PriorityPickerChip(priority = null, reflectValue = true, onSelect = {})
                PriorityPickerChip(priority = Importance.HIGH, reflectValue = true, onSelect = {})
                PriorityPickerChip(priority = Importance.MEDIUM, reflectValue = true, onSelect = {})
                PriorityPickerChip(priority = Importance.LOW, reflectValue = true, onSelect = {})
            }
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
