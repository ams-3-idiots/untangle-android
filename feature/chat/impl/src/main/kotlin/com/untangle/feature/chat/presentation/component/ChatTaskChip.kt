package com.untangle.feature.chat.presentation.component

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
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.untangle.core.designsystem.icon.UntangleIcons
import com.untangle.core.designsystem.theme.UntangleTheme

/** Figma Chip/Task mention의 Surface 축 — 입력바([Input])와 보낸 말풍선([Bubble]). */
internal enum class ChatTaskChipSurface { Input, Bubble }

@Composable
internal fun ChatTaskChip(
    title: String,
    surface: ChatTaskChipSurface,
    modifier: Modifier = Modifier,
    /** 가리키는 할 일이 없어진 칩. Figma에 변형이 없어 칩 전체를 흐리게 그린다. */
    dimmed: Boolean = false,
) {
    val colors = UntangleTheme.colors
    // accent는 체크 원과 제목 글자, onAccent는 원 안의 체크다.
    val (background, accent, onAccent) = when (surface) {
        ChatTaskChipSurface.Input -> Triple(colors.background.lightViolet, colors.primary.dark, colors.staticWhite)
        ChatTaskChipSurface.Bubble -> Triple(colors.primary.dark, colors.staticWhite, colors.primary.dark)
    }
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(UntangleTheme.dimens.space1),
        modifier = modifier
            .alpha(if (dimmed) DIMMED_ALPHA else 1f)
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
private const val DIMMED_ALPHA = 0.5f

@Preview(showBackground = true)
@Composable
private fun ChatTaskChipPreview() {
    UntangleTheme {
        Row(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.padding(8.dp),
        ) {
            ChatTaskChip(title = "보고서 쓰기", surface = ChatTaskChipSurface.Input)
            ChatTaskChip(title = "보고서 쓰기", surface = ChatTaskChipSurface.Bubble)
            ChatTaskChip(title = "지워진 할 일", surface = ChatTaskChipSurface.Bubble, dimmed = true)
        }
    }
}
