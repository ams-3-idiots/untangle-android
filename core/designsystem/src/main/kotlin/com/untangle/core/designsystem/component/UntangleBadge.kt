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
import com.untangle.core.designsystem.theme.PriorityLevel
import com.untangle.core.designsystem.theme.UntangleTheme
import com.untangle.core.designsystem.theme.defaultBadgeLabel

/**
 * The generic static pill label (Figma [Component] Chip — Chip(Btn)/Level `82:932`, #97).
 * A tinted pill around a `caption2` label, horizontal padding 10 / vertical 6, with an
 * optional 12dp [leadingIcon] (the Level chips' ⚑ flag). Not clickable — purely a
 * status/category marker. Importance badges (중요도 3단계 높음/중간/낮음, TEA-295) are a
 * call-site mapping: `UntangleBadge(text = level.defaultBadgeLabel(),
 * backgroundColor = colors.priority(level).light,
 * contentColor = colors.priority(level).strong)`.
 *
 * NOTE(#97): the design's 5dp corner radius now has a token (`shapes.xs` — Round 재피닝);
 * switching the badge off `pill` is deferred to the consuming-screen rebuilds (#99/#100).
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
            .clip(UntangleTheme.shapes.pill)
            .background(backgroundColor)
            .padding(horizontal = 10.dp, vertical = 6.dp),
    ) {
        if (leadingIcon != null) {
            // 우선순위 배지의 ⚑ 글리프는 소비 화면(#99/#100)에서 UntangleIcons.Flag로 전달 — 아톰은 ImageVector만 받는다.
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
        Row(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.padding(8.dp),
        ) {
            UntangleBadge(text = "AI 제안")
            PriorityLevel.entries.forEach { level ->
                UntangleBadge(
                    text = level.defaultBadgeLabel(),
                    backgroundColor = UntangleTheme.colors.priority(level).light,
                    contentColor = UntangleTheme.colors.priority(level).strong,
                )
            }
        }
    }
}
