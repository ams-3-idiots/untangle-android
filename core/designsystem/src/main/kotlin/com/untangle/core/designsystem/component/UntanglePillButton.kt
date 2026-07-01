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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.untangle.core.designsystem.theme.UntangleColors
import com.untangle.core.designsystem.theme.UntangleTheme

/** Colour variants for [UntanglePillButton] (DESIGN-SPEC §2/§3 action buttons). */
enum class UntanglePillButtonStyle { Sage, Lavender, Sky, Neutral, Dark }

/**
 * Pill-shaped action button (sheet actions, flow CTAs). Primary = [UntanglePillButtonStyle.Sage].
 * Neutral is the muted "secondary" (수정 / 더 가볍게) on `paperSunk`. 0.95 press-shrink.
 */
@Composable
fun UntanglePillButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    style: UntanglePillButtonStyle = UntanglePillButtonStyle.Sage,
    leadingIcon: ImageVector? = null,
    enabled: Boolean = true,
) {
    val spec = style.spec(UntangleTheme.colors)
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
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
            .padding(horizontal = 20.dp, vertical = 12.dp),
    ) {
        if (leadingIcon != null) {
            Icon(
                imageVector = leadingIcon,
                contentDescription = null,
                tint = spec.foreground,
                modifier = Modifier.size(18.dp),
            )
        }
        Text(
            text = text,
            color = spec.foreground,
            style = UntangleTheme.typography.labelLarge,
            fontWeight = FontWeight.Bold,
        )
    }
}

private data class PillSpec(val background: Color, val foreground: Color, val border: Color?)

private fun UntanglePillButtonStyle.spec(c: UntangleColors): PillSpec = when (this) {
    UntanglePillButtonStyle.Sage -> PillSpec(c.sage, c.white, null)
    UntanglePillButtonStyle.Lavender -> PillSpec(c.lavenderSurface, c.lavenderInk, null)
    UntanglePillButtonStyle.Sky -> PillSpec(c.skySurface, c.skyInk, null)
    UntanglePillButtonStyle.Neutral -> PillSpec(c.paperSunk, c.ink, c.border)
    UntanglePillButtonStyle.Dark -> PillSpec(c.slab1, c.white, null)
}
