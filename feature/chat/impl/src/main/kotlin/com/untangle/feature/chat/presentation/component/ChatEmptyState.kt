package com.untangle.feature.chat.presentation.component

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.untangle.core.designsystem.component.UntangleCard
import com.untangle.core.designsystem.icon.UntangleIcons
import com.untangle.core.designsystem.theme.UntangleTheme
import com.untangle.feature.chat.R

private val FEATURE_CARD_WIDTH = 156.dp
private val FEATURE_CARD_MIN_HEIGHT = 116.dp
private val FEATURE_CARD_PADDING = 14.dp

/** 빈 대화의 가운데 인사(Figma `2419:69998`) — 말풍선이 아니라 화면이 그리는 고정 문구다. */
@Composable
internal fun ChatGreeting(modifier: Modifier = Modifier) {
    Column(
        modifier = modifier,
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(UntangleTheme.dimens.space2),
    ) {
        Text(
            text = stringResource(R.string.chat_greeting_title),
            style = UntangleTheme.typography.title2,
            color = UntangleTheme.colors.label.strong,
            textAlign = TextAlign.Center,
        )
        Text(
            text = stringResource(R.string.chat_greeting_body),
            style = UntangleTheme.typography.body4,
            color = UntangleTheme.colors.label.neutral,
            textAlign = TextAlign.Center,
        )
    }
}

/**
 * 빈 대화의 입력바 위 네모 칩 줄(Figma Card/Feature `2414:88508`) — 순서는 고정이고 [쪼개기]만 [splitVisible]일 때 빠진다.
 * 넘치면 줄을 바꾸지 않고 가로로 민다.
 */
@Composable
internal fun ChatFeatureChips(
    splitVisible: Boolean,
    onDump: () -> Unit,
    onSplit: () -> Unit,
    onSchedule: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(modifier = modifier.fillMaxWidth()) {
        Text(
            text = stringResource(R.string.chat_chip_label),
            style = UntangleTheme.typography.caption1,
            color = UntangleTheme.colors.label.neutral,
            modifier = Modifier.padding(horizontal = UntangleTheme.dimens.gutter),
        )
        Spacer(modifier = Modifier.height(UntangleTheme.dimens.space2))
        Row(
            // 글자가 커져 설명이 길어진 카드에 나머지 카드의 높이를 맞춘다.
            modifier = Modifier
                .horizontalScroll(rememberScrollState())
                .height(IntrinsicSize.Min)
                .padding(horizontal = UntangleTheme.dimens.gutter),
            horizontalArrangement = Arrangement.spacedBy(UntangleTheme.dimens.space2),
        ) {
            FeatureCard(
                icon = UntangleIcons.Message,
                title = stringResource(R.string.chat_chip_dump),
                description = stringResource(R.string.chat_chip_dump_desc),
                onClick = onDump,
            )
            if (splitVisible) {
                FeatureCard(
                    icon = UntangleIcons.Scissors,
                    title = stringResource(R.string.chat_chip_split),
                    description = stringResource(R.string.chat_chip_split_desc),
                    onClick = onSplit,
                )
            }
            FeatureCard(
                icon = UntangleIcons.Calendar,
                title = stringResource(R.string.chat_chip_schedule),
                description = stringResource(R.string.chat_chip_schedule_desc),
                onClick = onSchedule,
            )
        }
    }
}

@Composable
private fun FeatureCard(
    icon: ImageVector,
    title: String,
    description: String,
    onClick: () -> Unit,
) {
    // 시안의 모서리 16은 Rounding 변수가 아니라 스케일 최근접인 `lg`(15)로 스냅한다.
    UntangleCard(
        onClick = onClick,
        modifier = Modifier
            .width(FEATURE_CARD_WIDTH)
            .heightIn(min = FEATURE_CARD_MIN_HEIGHT)
            .fillMaxHeight(),
        shape = UntangleTheme.shapes.lg,
        borderColor = UntangleTheme.colors.line.grid,
        contentPadding = PaddingValues(FEATURE_CARD_PADDING),
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = UntangleTheme.colors.primary.normal,
            modifier = Modifier.size(UntangleTheme.dimens.space5),
        )
        Spacer(modifier = Modifier.height(UntangleTheme.dimens.space2))
        Text(text = title, style = UntangleTheme.typography.label1, color = UntangleTheme.colors.label.strong)
        Spacer(modifier = Modifier.height(UntangleTheme.dimens.space2))
        Text(text = description, style = UntangleTheme.typography.caption2, color = UntangleTheme.colors.label.neutral)
    }
}

@Preview(showBackground = true)
@Composable
private fun ChatEmptyStatePreview() {
    UntangleTheme {
        Column(verticalArrangement = Arrangement.spacedBy(UntangleTheme.dimens.space10)) {
            ChatGreeting(modifier = Modifier.fillMaxWidth())
            ChatFeatureChips(splitVisible = true, onDump = {}, onSplit = {}, onSchedule = {})
        }
    }
}
