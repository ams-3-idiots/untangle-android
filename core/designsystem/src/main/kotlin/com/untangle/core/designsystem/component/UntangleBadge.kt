package com.untangle.core.designsystem.component

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.height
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

private val BadgeHeight = 22.dp

@Composable
fun UntangleBadge(
    text: String,
    modifier: Modifier = Modifier,
    leadingIcon: ImageVector? = null,
    backgroundColor: Color = UntangleTheme.colors.background.lightViolet,
    contentColor: Color = UntangleTheme.colors.primary.strong,
    textStyle: TextStyle = UntangleTheme.typography.caption1,
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(UntangleTheme.dimens.space1),
        modifier = modifier
            .clip(UntangleTheme.shapes.pill)
            .background(backgroundColor)
            .height(BadgeHeight)
            .padding(horizontal = UntangleTheme.dimens.space2),
    ) {
        if (leadingIcon != null) {
            Icon(
                imageVector = leadingIcon,
                contentDescription = null,
                tint = contentColor,
                modifier = Modifier.size(UntangleTheme.dimens.space3),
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
