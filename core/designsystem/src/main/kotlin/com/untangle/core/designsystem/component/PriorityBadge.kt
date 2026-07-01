package com.untangle.core.designsystem.component

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.untangle.core.designsystem.theme.PriorityLevel
import com.untangle.core.designsystem.theme.UntangleTheme
import com.untangle.core.designsystem.theme.defaultBadgeLabel

/**
 * Priority section pill (DESIGN-SPEC §2): a rounded label tinted with the section's
 * badge background/foreground. Feature bridges its domain priority with
 * `PriorityLevel.entries[todo.priority.ordinal]`.
 *
 * @param priority which section colour set to use.
 * @param label defaults to the spec microcopy ([defaultBadgeLabel]); override if needed.
 */
@Composable
fun PriorityBadge(
    priority: PriorityLevel,
    modifier: Modifier = Modifier,
    label: String = priority.defaultBadgeLabel(),
) {
    val colors = UntangleTheme.colors.priority(priority)
    Text(
        text = label,
        color = colors.badgeForeground,
        style = UntangleTheme.typography.labelMedium,
        fontWeight = FontWeight.Bold,
        modifier = modifier
            .clip(UntangleTheme.shapes.pill)
            .background(colors.badgeBackground)
            .padding(horizontal = 10.dp, vertical = 4.dp),
    )
}
