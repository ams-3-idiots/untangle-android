package com.untangle.feature.notice.presentation.component

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.tooling.preview.Preview
import com.untangle.core.designsystem.component.UntangleBadge
import com.untangle.core.designsystem.component.UntangleCard
import com.untangle.core.designsystem.component.UntangleIconCircle
import com.untangle.core.designsystem.icon.UntangleIcons
import com.untangle.core.designsystem.theme.UntangleTheme
import com.untangle.feature.notice.R
import com.untangle.feature.notice.domain.model.Notice
import coil3.compose.AsyncImage
import java.time.Instant

@Composable
internal fun NoticeCard(
    notice: Notice,
    date: String,
    isExpanded: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = UntangleTheme.colors
    val dimens = UntangleTheme.dimens
    val typography = UntangleTheme.typography
    val unreadDescription = stringResource(R.string.notice_card_cd_unread)
    val expandedDescription = stringResource(R.string.notice_card_cd_expanded)
    val collapsedDescription = stringResource(R.string.notice_card_cd_collapsed)
    val clickLabel = stringResource(
        if (isExpanded) R.string.notice_card_cd_collapse_action else R.string.notice_card_cd_expand_action,
    )
    val cardStateDescription = listOfNotNull(
        unreadDescription.takeUnless { notice.isRead },
        if (isExpanded) expandedDescription else collapsedDescription,
    ).joinToString()

    UntangleCard(
        onClick = onClick,
        contentPadding = androidx.compose.foundation.layout.PaddingValues(),
        modifier = modifier
            .fillMaxWidth()
            .semantics {
                if (cardStateDescription.isNotEmpty()) {
                    stateDescription = cardStateDescription
                }
                onClick(label = clickLabel, action = null)
            },
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(
                    start = dimens.space5,
                    end = dimens.space4,
                    top = dimens.space4,
                    bottom = dimens.space4,
                ),
            horizontalArrangement = Arrangement.spacedBy(dimens.space3),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box {
                UntangleIconCircle(size = dimens.space10) {
                    Icon(
                        imageVector = if (notice.isPersonal) UntangleIcons.Message else UntangleIcons.Megaphone,
                        contentDescription = null,
                        modifier = Modifier.size(dimens.space5),
                    )
                }
                if (!notice.isRead) {
                    Box(
                        modifier = Modifier
                            .align(Alignment.TopEnd)
                            .size(dimens.space3)
                            .drawBehind {
                                drawCircle(color = colors.staticWhite)
                                drawCircle(
                                    color = colors.priorityHigh.strong,
                                    radius = size.minDimension / 3f,
                                )
                            },
                    )
                }
            }

            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(dimens.space1),
            ) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(dimens.space1),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    if (notice.isPersonal) {
                        UntangleBadge(
                            text = stringResource(R.string.notice_personal_label),
                            backgroundColor = colors.primary.lighter,
                            contentColor = colors.primary.dark,
                        )
                    }
                    Text(
                        text = date,
                        style = typography.caption1,
                        color = colors.label.alternative,
                    )
                }
                Text(
                    text = notice.title,
                    style = if (notice.isRead) typography.body1 else typography.subtitle1,
                    color = if (notice.isRead) colors.label.normal else colors.label.strong,
                )
            }

            Icon(
                imageVector = if (isExpanded) UntangleIcons.ArrowUp else UntangleIcons.ArrowDown,
                contentDescription = null,
                tint = colors.label.alternative,
                modifier = Modifier.size(dimens.space5),
            )
        }

        if (isExpanded) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = dimens.space5)
                    .padding(bottom = dimens.space5),
            ) {
                HorizontalDivider(
                    thickness = dimens.hairline,
                    color = colors.line.light,
                )
                Spacer(Modifier.size(dimens.space3))
                notice.imageUrl?.let { imageUrl -> NoticeImage(imageUrl) }
                Text(
                    text = notice.body,
                    style = typography.body4,
                    color = colors.label.neutral,
                )
            }
        }
    }
}

@Composable
private fun NoticeImage(imageUrl: String) {
    var isVisible by remember(imageUrl) { mutableStateOf(true) }
    if (!isVisible) return

    val shape = UntangleTheme.shapes.lg
    AsyncImage(
        model = imageUrl,
        contentDescription = null,
        modifier = Modifier
            .fillMaxWidth()
            .aspectRatio(NOTICE_IMAGE_ASPECT_RATIO)
            .clip(shape)
            .background(UntangleTheme.colors.background.lightViolet, shape),
        contentScale = ContentScale.Crop,
        onError = { isVisible = false },
    )
    Spacer(Modifier.size(UntangleTheme.dimens.space3))
}

private const val NOTICE_IMAGE_ASPECT_RATIO = 314f / 177f

@Preview(showBackground = true, backgroundColor = 0xFFF9F9FB)
@Composable
private fun NoticeCardPreview() {
    UntangleTheme {
        NoticeCard(
            notice = Notice(
                id = "notice-1",
                title = "문의하신 동기화 문제를 확인했어요",
                body = "알려주신 기기에서 할 일이 늦게 맞춰지던 원인을 찾았어요.",
                imageUrl = null,
                createdAt = Instant.parse("2026-10-05T00:00:00Z"),
                isPersonal = true,
                isRead = false,
            ),
            date = "10월 5일",
            isExpanded = true,
            onClick = {},
            modifier = Modifier.padding(UntangleTheme.dimens.space6),
        )
    }
}
