package com.untangle.core.designsystem.component

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.untangle.core.designsystem.theme.PriorityLevel
import com.untangle.core.designsystem.theme.UntangleTheme
import com.untangle.core.designsystem.theme.defaultBadgeLabel

/**
 * The generic static pill label (TEA-293 atom restructure — generalises the old
 * `PriorityBadge`). A tinted pill around a `caption1` label, horizontal padding 10 /
 * vertical 4. Not clickable — purely a status/category marker. Importance badges
 * (중요도 3단계 높음/중간/낮음, TEA-295) are a call-site mapping:
 * `UntangleBadge(text = level.defaultBadgeLabel(),
 * backgroundColor = colors.priority(level).badgeBackground,
 * contentColor = colors.priority(level).badgeForeground)`.
 */
@Composable
fun UntangleBadge(
    text: String,
    modifier: Modifier = Modifier,
    backgroundColor: Color = UntangleTheme.colors.primaryTint,
    contentColor: Color = UntangleTheme.colors.primaryDeep,
    textStyle: TextStyle = UntangleTheme.typography.caption1,
) {
    Text(
        text = text,
        color = contentColor,
        style = textStyle,
        modifier = modifier
            .clip(UntangleTheme.shapes.pill)
            .background(backgroundColor)
            .padding(horizontal = 10.dp, vertical = 4.dp),
    )
}

@Preview(showBackground = true)
@Composable
private fun UntangleBadgePreview() {
    UntangleTheme {
        Row(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.padding(8.dp),
        ) {
            UntangleBadge(text = "AI 제안")
            PriorityLevel.entries.forEach { level ->
                UntangleBadge(
                    text = level.defaultBadgeLabel(),
                    backgroundColor = UntangleTheme.colors.priority(level).badgeBackground,
                    contentColor = UntangleTheme.colors.priority(level).badgeForeground,
                )
            }
        }
    }
}
