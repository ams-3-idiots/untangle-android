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
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.untangle.core.designsystem.theme.UntangleTheme

/**
 * The generic static pill label (Figma [Component] Chip — Chip(Btn)/Level `82:932`).
 * A tinted `shapes.xs` (5dp, the Level-chip radius) container around a `caption2`
 * label, horizontal padding 10 / vertical 6, optional 12dp [leadingIcon]. Not
 * clickable — purely a status/category marker. Importance badges are a call-site
 * mapping: `UntangleBadge(text = stringResource(importance.labelRes), backgroundColor =
 * colors.priority(importance).light, contentColor = colors.priority(importance).strong)`
 * (the `priority(Importance)` colour mapping lives in core:ui).
 */
@Composable
fun UntangleBadge(
    text: String,
    modifier: Modifier = Modifier,
    leadingIcon: ImageVector? = null,
    backgroundColor: Color = UntangleTheme.colors.primary.lighter,
    contentColor: Color = UntangleTheme.colors.primary.dark,
    textStyle: TextStyle = UntangleTheme.typography.caption2,
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(UntangleTheme.dimens.space1),
        modifier = modifier
            .clip(UntangleTheme.shapes.xs)
            .background(backgroundColor)
            .padding(horizontal = 10.dp, vertical = 6.dp),
    ) {
        if (leadingIcon != null) {
            // 아톰은 ImageVector만 받는다 — 글리프 선택은 소비 화면 소관.
            Icon(
                imageVector = leadingIcon,
                contentDescription = null,
                tint = contentColor,
                modifier = Modifier.size(12.dp),
            )
        }
        Text(
            text = text,
            color = contentColor,
            style = textStyle,
        )
    }
}

@Preview(showBackground = true)
@Composable
private fun UntangleBadgePreview() {
    UntangleTheme {
        val colors = UntangleTheme.colors
        Row(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.padding(8.dp),
        ) {
            UntangleBadge(text = "AI 제안")
            listOf(
                "높음" to colors.priorityHigh,
                "중간" to colors.priorityMedium,
                "낮음" to colors.priorityLow,
            ).forEach { (label, pc) ->
                UntangleBadge(
                    text = label,
                    backgroundColor = pc.light,
                    contentColor = pc.strong,
                )
            }
        }
    }
}
