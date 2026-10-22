package com.untangle.core.designsystem.component

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.untangle.core.designsystem.icon.UntangleIcons
import com.untangle.core.designsystem.theme.UntangleTheme

/** Figma Chip/Task mention의 Surface 축 — 입력바([Input])와 보낸 말풍선([Bubble]). */
enum class UntangleTaskMentionSurface { Input, Bubble }

@Composable
fun UntangleTaskMentionChip(
    title: String,
    surface: UntangleTaskMentionSurface,
    modifier: Modifier = Modifier,
) {
    val colors = UntangleTheme.colors
    // accent는 체크 원과 제목 글자, onAccent는 원 안의 체크다.
    val (background, accent, onAccent) = when (surface) {
        UntangleTaskMentionSurface.Input -> Triple(colors.background.lightViolet, colors.primary.dark, colors.staticWhite)
        UntangleTaskMentionSurface.Bubble -> Triple(colors.primary.dark, colors.staticWhite, colors.primary.dark)
    }
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(UntangleTheme.dimens.space1),
        modifier = modifier
            .clip(UntangleTheme.shapes.xs)
            .background(background)
            .padding(UntangleTheme.dimens.space1),
    ) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier.size(CHECK_CIRCLE_SIZE).clip(CircleShape).background(accent),
        ) {
            Icon(
                imageVector = UntangleIcons.Check,
                contentDescription = null,
                tint = onAccent,
                modifier = Modifier.size(CHECK_ICON_SIZE),
            )
        }
        Text(
            text = title,
            color = accent,
            style = UntangleTheme.typography.label1,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

private val CHECK_CIRCLE_SIZE = 14.dp
private val CHECK_ICON_SIZE = 10.dp

@Preview(showBackground = true)
@Composable
private fun UntangleTaskMentionChipPreview() {
    UntangleTheme {
        Row(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.padding(8.dp),
        ) {
            UntangleTaskMentionChip(title = "보고서 쓰기", surface = UntangleTaskMentionSurface.Input)
            UntangleTaskMentionChip(title = "보고서 쓰기", surface = UntangleTaskMentionSurface.Bubble)
        }
    }
}
