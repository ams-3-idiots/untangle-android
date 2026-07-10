package com.untangle.core.designsystem.component

import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.untangle.core.designsystem.theme.PriorityLevel
import com.untangle.core.designsystem.theme.UntangleTheme

/**
 * Untangle's circular checkbox (TEA-293 atom restructure — renamed from `CheckCircle`):
 * unchecked = hollow ring with a 2dp border; checked = filled disc with a white check
 * glyph. 28dp by default; tapping anywhere on it fires [onToggle] with a press-shrink
 * feedback ([pressScaleClickable], `Role.Checkbox`), and the fill/ring cross-fades on
 * toggle so the transition reads as a settle rather than a hard swap.
 *
 * [color] tints the control: when `null` the checkbox uses the neutral default slots
 * (`label.disable` ring / `primary.normal` fill); when set, both the unchecked ring and
 * the checked fill use that colour (the check glyph stays white). This is the seam
 * feature:todo uses to encode importance on the checkbox itself (TEA-295 §4-C —
 * `colors.priority(level)` family), so the atom stays domain-free.
 *
 * @param checked whether the box is currently ticked.
 * @param onToggle fired on tap (hoisted — the atom owns no state).
 * @param size overall diameter; defaults to `dimens.checkCircle` (28dp).
 * @param color optional tint for ring + fill; `null` keeps the default neutral slots.
 */
@Composable
fun UntangleCheckbox(
    checked: Boolean,
    onToggle: () -> Unit,
    modifier: Modifier = Modifier,
    size: Dp = UntangleTheme.dimens.checkCircle,
    color: Color? = null,
) {
    val fillColor = color ?: UntangleTheme.colors.primary.normal
    val ringColor = color ?: UntangleTheme.colors.label.disable

    // Cross-fade the fill (transparent ↔ solid) and the border colour so a toggle settles
    // instead of hard-swapping; when checked the border matches the fill → a solid disc.
    val animatedFill by animateColorAsState(
        targetValue = if (checked) fillColor else Color.Transparent,
        label = "checkboxFill",
    )
    val animatedBorder by animateColorAsState(
        targetValue = if (checked) fillColor else ringColor,
        label = "checkboxBorder",
    )

    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .size(size)
            .clip(CircleShape)
            .pressScaleClickable(onClick = onToggle, role = Role.Checkbox)
            .semantics { contentDescription = if (checked) "완료됨" else "미완료" }
            .background(animatedFill, CircleShape)
            .border(2.dp, animatedBorder, CircleShape),
    ) {
        if (checked) {
            Icon(
                imageVector = Icons.Filled.Check,
                contentDescription = null,
                tint = UntangleTheme.colors.staticWhite,
                modifier = Modifier.size(size * 0.6f),
            )
        }
    }
}

@Preview(showBackground = true)
@Composable
private fun UntangleCheckboxPreview() {
    UntangleTheme {
        Column(
            modifier = Modifier.padding(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            // Default neutral slots (label.disable ring / primary.normal fill).
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                UntangleCheckbox(checked = false, onToggle = {})
                UntangleCheckbox(checked = true, onToggle = {})
            }
            // Importance-coloured (TEA-295 §4-C) — ring + fill tinted per level.
            PriorityLevel.entries.forEach { level ->
                val tint = UntangleTheme.colors.priority(level).strong
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    UntangleCheckbox(checked = false, onToggle = {}, color = tint)
                    UntangleCheckbox(checked = true, onToggle = {}, color = tint)
                }
            }
        }
    }
}
