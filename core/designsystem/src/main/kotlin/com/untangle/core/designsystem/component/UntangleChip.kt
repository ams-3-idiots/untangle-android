package com.untangle.core.designsystem.component

import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.untangle.core.designsystem.theme.UntangleColors
import com.untangle.core.designsystem.theme.UntangleTheme

/**
 * Colour variants for [UntangleChip] (DESIGN-SPEC(TEA-293) §5).
 * [Primary] is the active/selected look (primary.lighter fill + primary.normal text, no border);
 * [Neutral] is the inactive look (background.basic fill + label.assistive hairline + label.strong text).
 */
enum class UntangleChipStyle { Primary, Lavender, Mint, Dark, Neutral }

/**
 * Pill chip used for selectable actions (task picker, answer chips, filters). Tinted
 * per [style], with 0.95 press-shrink. Optional [leadingIcon]; [iconTint] overrides
 * the icon colour (e.g. the yellow brain glyph on the dark "브레인덤프" chip).
 */
@Composable
fun UntangleChip(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    style: UntangleChipStyle = UntangleChipStyle.Primary,
    leadingIcon: ImageVector? = null,
    iconTint: Color? = null,
    enabled: Boolean = true,
) {
    val spec = style.spec(UntangleTheme.colors)
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        modifier = modifier
            .pressScaleClickable(onClick = onClick, enabled = enabled)
            .clip(UntangleTheme.shapes.pill)
            .background(spec.background)
            .then(
                if (spec.border != null) {
                    Modifier.border(UntangleTheme.dimens.hairline, spec.border, UntangleTheme.shapes.pill)
                } else {
                    Modifier
                },
            )
            .padding(horizontal = 15.dp, vertical = 8.dp),
    ) {
        if (leadingIcon != null) {
            Icon(
                imageVector = leadingIcon,
                contentDescription = null,
                tint = iconTint ?: spec.foreground,
                modifier = Modifier.size(16.dp),
            )
        }
        Text(
            text = text,
            color = spec.foreground,
            style = UntangleTheme.typography.subtitle2,
        )
    }
}

private data class ChipSpec(val background: Color, val foreground: Color, val border: Color?)

/** Resolve the colour spec for a chip style. */
private fun UntangleChipStyle.spec(c: UntangleColors): ChipSpec = when (this) {
    UntangleChipStyle.Primary -> ChipSpec(c.primary.lighter, c.primary.normal, null)
    UntangleChipStyle.Lavender -> ChipSpec(c.background.lightViolet, c.primary.dark, null)
    UntangleChipStyle.Mint -> ChipSpec(c.priorityLow.light, c.priorityLow.strong, null)
    UntangleChipStyle.Dark -> ChipSpec(c.staticBlack, c.staticWhite, null)
    UntangleChipStyle.Neutral -> ChipSpec(c.background.basic, c.label.strong, c.label.assistive)
}

@Preview(showBackground = true)
@Composable
private fun UntangleChipPreview() {
    UntangleTheme {
        Row(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.padding(8.dp),
        ) {
            UntangleChip(text = "활성", onClick = {})
            UntangleChip(text = "비활성", onClick = {}, style = UntangleChipStyle.Neutral)
        }
    }
}
