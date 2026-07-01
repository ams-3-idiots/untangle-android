package com.untangle.core.designsystem.component

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.untangle.core.designsystem.theme.UntangleColors
import com.untangle.core.designsystem.theme.UntangleTheme

/** Colour variants for [UntangleChip] (DESIGN-SPEC §3 task-picker chips). */
enum class UntangleChipStyle { Sage, Lavender, Sky, Dark }

/**
 * Pill chip used for selectable actions (task picker, answer chips). Tinted per [style],
 * with 0.95 press-shrink. Optional [leadingIcon]; [iconTint] overrides the icon colour
 * (e.g. the yellow brain glyph on the dark "브레인덤프" chip).
 */
@Composable
fun UntangleChip(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    style: UntangleChipStyle = UntangleChipStyle.Sage,
    leadingIcon: ImageVector? = null,
    iconTint: Color? = null,
    enabled: Boolean = true,
) {
    val (background, foreground) = style.colors(UntangleTheme.colors)
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        modifier = modifier
            .pressScaleClickable(onClick = onClick, enabled = enabled)
            .clip(UntangleTheme.shapes.pill)
            .background(background)
            .padding(horizontal = 15.dp, vertical = 8.dp),
    ) {
        if (leadingIcon != null) {
            Icon(
                imageVector = leadingIcon,
                contentDescription = null,
                tint = iconTint ?: foreground,
                modifier = Modifier.size(16.dp),
            )
        }
        Text(
            text = text,
            color = foreground,
            style = UntangleTheme.typography.bodySmall,
            fontWeight = FontWeight.Bold,
        )
    }
}

/** Resolve (background, foreground) for a chip style. */
internal fun UntangleChipStyle.colors(c: UntangleColors): Pair<Color, Color> = when (this) {
    UntangleChipStyle.Sage -> c.sageTint to c.sageDeep
    UntangleChipStyle.Lavender -> c.lavenderSurface to c.lavenderInk
    UntangleChipStyle.Sky -> c.skySurface to c.skyInk
    UntangleChipStyle.Dark -> c.slab1 to c.white
}
