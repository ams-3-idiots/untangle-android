package com.untangle.core.ui.component

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Flag
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp
import com.untangle.core.designsystem.component.UntangleChip
import com.untangle.core.designsystem.component.UntangleChipStyle
import com.untangle.core.designsystem.theme.PriorityLevel
import com.untangle.core.designsystem.theme.UntangleTheme
import com.untangle.core.designsystem.theme.defaultBadgeLabel

/*
 * Shared attribute picker chips + dropdown (core:ui, TEA-326 승격 [#84]).
 *
 * 전부 **도메인-free**: 값은 `PriorityLevel`(designsystem 토큰 enum) / `Int?`(분) / 임의 제네릭 `T`만
 * 다루고 어떤 feature 도메인 타입도 참조하지 않는다. 각 피처는 자기 도메인(예: Importance)↔`PriorityLevel`
 * 매핑을 **호출부에서** 수행한 뒤 이 칩들에 넘긴다.
 *
 * 소비자: core:ui `UntangleDetailSheet`(chip row) + feature add/edit 시트(피처가 직접 조합).
 * 이전 원본: feature:todo `presentation/component/AttributePicker.kt`의 `ImportancePickerChip`/
 * `EstimatePickerChip`/`AttributeDropdownMenu`/`PickerOption` — 이 파일이 도메인-free 정본.
 */

/** One [사진4]-dropdown option: a value, its label, a leading glyph, and an optional glyph tint. */
class PickerOption<T>(
    val value: T,
    val label: String,
    val icon: ImageVector,
    val iconTint: Color? = null,
)

/**
 * The [사진4]-style attribute dropdown (shared by the detail sheet + feature add/edit sheets): a
 * white, rounded [DropdownMenu] whose rows are `icon + label + a trailing ✓ when current`. Anchored
 * by the [Box] the caller wraps around its picker chip. Generic + domain-free — any option type [T].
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
    DropdownMenu(
        expanded = expanded,
        onDismissRequest = onDismiss,
        modifier = Modifier.background(colors.background.basic),
    ) {
        options.forEach { option ->
            DropdownMenuItem(
                text = { Text(option.label, style = UntangleTheme.typography.body1, color = colors.label.strong) },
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
                            imageVector = Icons.Filled.Check,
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
 * 우선순위 picker chip (도메인-free — `PriorityLevel` 기반): tapping opens the [사진4] dropdown
 * 높음/중간/낮음, each with its priority-coloured flag. When [reflectValue] the picked level shows in
 * the chip label (add sheet); otherwise the chip stays "우선순위" (edit/detail sheet — the current
 * value is the dropdown's ✓). Each feature maps its own domain enum ↔ [PriorityLevel] at the call site.
 */
@Composable
fun PriorityPickerChip(
    priority: PriorityLevel?,
    reflectValue: Boolean,
    onSelect: (PriorityLevel) -> Unit,
) {
    val colors = UntangleTheme.colors
    var open by remember { mutableStateOf(false) }
    val label = if (reflectValue && priority != null) priority.defaultBadgeLabel() else "우선순위"
    Box {
        UntangleChip(
            text = label,
            leadingIcon = Icons.Filled.Flag,
            onClick = { open = true },
            style = UntangleChipStyle.Neutral,
        )
        AttributeDropdownMenu(
            expanded = open,
            options = PriorityLevel.entries.map { pl ->
                PickerOption(pl, pl.defaultBadgeLabel(), Icons.Filled.Flag, colors.priority(pl).strong)
            },
            selected = priority,
            onSelect = onSelect,
            onDismiss = { open = false },
        )
    }
}

/**
 * 걸리는 시간 picker chip (도메인-free — `Int?` 분 기반): tapping opens the [사진4] dropdown
 * 5분/15분/30분/1시간 (+ 없음 to clear). When [reflectValue] the picked estimate shows in the chip
 * label (add sheet); otherwise the chip stays "걸리는 시간" (edit/detail sheet).
 */
@Composable
fun EstimatePickerChip(
    minutes: Int?,
    reflectValue: Boolean,
    onSelect: (Int?) -> Unit,
) {
    var open by remember { mutableStateOf(false) }
    val label = if (reflectValue && minutes != null) estimateLabel(minutes) else "걸리는 시간"
    Box {
        UntangleChip(
            text = label,
            leadingIcon = Icons.Filled.Schedule,
            onClick = { open = true },
            style = UntangleChipStyle.Neutral,
        )
        AttributeDropdownMenu(
            expanded = open,
            options = ESTIMATE_PRESETS.map { m ->
                PickerOption<Int?>(m, estimateLabel(m), Icons.Filled.Schedule)
            } + PickerOption<Int?>(null, "없음", Icons.Filled.Schedule),
            selected = minutes,
            onSelect = onSelect,
            onDismiss = { open = false },
        )
    }
}

/** Human estimate label — 60의 배수는 "N시간", 그 외 "N분" (chip/dropdown). */
fun estimateLabel(minutes: Int): String =
    if (minutes >= 60 && minutes % 60 == 0) "${minutes / 60}시간" else "${minutes}분"

/** 걸리는 시간 preset minutes (dropdown) — labels derived via [estimateLabel] (single source). */
val ESTIMATE_PRESETS: List<Int> = listOf(5, 15, 30, 60)
