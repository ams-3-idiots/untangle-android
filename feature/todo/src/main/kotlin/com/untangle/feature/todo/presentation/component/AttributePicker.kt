package com.untangle.feature.todo.presentation.component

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
import com.untangle.feature.todo.domain.model.Importance

/** One [사진4]-dropdown option: a value, its label, a leading glyph, and an optional glyph tint. */
internal class PickerOption<T>(
    val value: T,
    val label: String,
    val icon: ImageVector,
    val iconTint: Color? = null,
)

/**
 * The [사진4]-style attribute dropdown (§4-C ②③ — shared by the edit + add sheets): a white,
 * rounded [DropdownMenu] whose rows are `icon + label + a trailing ✓ when current`. Anchored by
 * the [Box] the caller wraps around its picker chip.
 */
@Composable
internal fun <T> AttributeDropdownMenu(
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
        modifier = Modifier.background(colors.white),
    ) {
        options.forEach { option ->
            DropdownMenuItem(
                text = { Text(option.label, style = UntangleTheme.typography.body1, color = colors.ink) },
                leadingIcon = {
                    Icon(
                        imageVector = option.icon,
                        contentDescription = null,
                        tint = option.iconTint ?: colors.inkSoft,
                        modifier = Modifier.size(20.dp),
                    )
                },
                trailingIcon = {
                    if (option.value == selected) {
                        Icon(
                            imageVector = Icons.Filled.Check,
                            contentDescription = "선택됨",
                            tint = colors.primary,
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
 * 우선순위 picker chip (§4-C ②③): tapping opens the [사진4] dropdown 높음/중간/낮음, each with its
 * priority-coloured flag. When [reflectValue] the picked level shows in the chip label (add sheet);
 * otherwise the chip stays "우선순위" (edit sheet — the current value is the dropdown's ✓).
 */
@Composable
internal fun ImportancePickerChip(
    importance: Importance?,
    reflectValue: Boolean,
    onSelect: (Importance) -> Unit,
) {
    val colors = UntangleTheme.colors
    var open by remember { mutableStateOf(false) }
    val label = if (reflectValue && importance != null) {
        importance.toPriorityLevel().defaultBadgeLabel()
    } else {
        "우선순위"
    }
    Box {
        UntangleChip(
            text = label,
            leadingIcon = Icons.Filled.Flag,
            onClick = { open = true },
            style = UntangleChipStyle.Neutral,
        )
        AttributeDropdownMenu(
            expanded = open,
            options = Importance.entries.map { level ->
                val pl = level.toPriorityLevel()
                PickerOption(level, pl.defaultBadgeLabel(), Icons.Filled.Flag, colors.priority(pl).leftBorder)
            },
            selected = importance,
            onSelect = onSelect,
            onDismiss = { open = false },
        )
    }
}

/**
 * 걸리는 시간 picker chip (§4-C ②③): tapping opens the [사진4] dropdown 5분/15분/30분/1시간 (+ 없음
 * to clear). When [reflectValue] the picked estimate shows in the chip label (add sheet); otherwise
 * the chip stays "걸리는 시간" (edit sheet).
 */
@Composable
internal fun EstimatePickerChip(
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

/** Human estimate label — 60의 배수는 "N시간", 그 외 "N분" (§4-C ②③ chip/dropdown). */
internal fun estimateLabel(minutes: Int): String =
    if (minutes >= 60 && minutes % 60 == 0) "${minutes / 60}시간" else "${minutes}분"

/**
 * Domain [Importance] → designsystem [PriorityLevel] bridge. Explicit `when` (not an ordinal
 * index) so adding/reordering either enum is a compile error here rather than a silent colour
 * mis-map — the check-circle tint (§4-C ①) and both picker dropdowns route through this.
 */
internal fun Importance.toPriorityLevel(): PriorityLevel = when (this) {
    Importance.HIGH -> PriorityLevel.High
    Importance.MEDIUM -> PriorityLevel.Medium
    Importance.LOW -> PriorityLevel.Low
}

/** 걸리는 시간 preset minutes (§4-C ②③ dropdown) — labels derived via [estimateLabel] (single source). */
internal val ESTIMATE_PRESETS: List<Int> = listOf(5, 15, 30, 60)
