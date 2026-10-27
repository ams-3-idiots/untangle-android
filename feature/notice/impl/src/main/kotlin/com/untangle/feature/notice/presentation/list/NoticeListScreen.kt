package com.untangle.feature.notice.presentation.list

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import com.untangle.core.ui.component.appLocale
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.Preview
import com.untangle.core.designsystem.component.UntangleButton
import com.untangle.core.designsystem.component.UntangleButtonRole
import com.untangle.core.designsystem.component.UntangleButtonSize
import com.untangle.core.designsystem.component.UntangleIconCircle
import com.untangle.core.designsystem.icon.UntangleIcons
import com.untangle.core.designsystem.theme.UntangleTheme
import com.untangle.core.ui.component.UntangleLoadingState
import com.untangle.core.ui.component.UntangleScreenHeader
import com.untangle.feature.notice.R
import com.untangle.feature.notice.presentation.component.NoticeCard
import com.untangle.feature.notice.presentation.toNoticeListDate

@Composable
internal fun NoticeListScreen(
    state: NoticeListContract.State,
    onIntent: (NoticeListContract.Intent) -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = UntangleTheme.colors
    val locale = appLocale()
    val listDatePattern = stringResource(R.string.notice_list_date_pattern)

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(colors.background.gray)
            .statusBarsPadding(),
    ) {
        UntangleScreenHeader(
            title = stringResource(R.string.notice_screen_title),
            onBack = { onIntent(NoticeListContract.Intent.Back) },
        )

        when (val content = state.content) {
            NoticeListContract.Content.Loading -> UntangleLoadingState(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
                    .navigationBarsPadding(),
            )

            NoticeListContract.Content.Empty -> NoticeEmptyState(
                title = stringResource(R.string.notice_empty_title),
                description = stringResource(R.string.notice_empty_description),
                modifier = Modifier.weight(1f),
            )

            NoticeListContract.Content.Error -> NoticeEmptyState(
                title = stringResource(R.string.notice_error_title),
                description = stringResource(R.string.notice_error_description),
                actionLabel = stringResource(R.string.notice_error_retry),
                onAction = { onIntent(NoticeListContract.Intent.Retry) },
                modifier = Modifier.weight(1f),
            )

            is NoticeListContract.Content.Notices -> LazyColumn(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
                    .navigationBarsPadding(),
                contentPadding = PaddingValues(
                    start = UntangleTheme.dimens.gutter,
                    end = UntangleTheme.dimens.gutter,
                    top = UntangleTheme.dimens.space3,
                    bottom = UntangleTheme.dimens.space5,
                ),
                verticalArrangement = Arrangement.spacedBy(UntangleTheme.dimens.space3),
            ) {
                items(
                    items = content.items,
                    key = { it.id },
                ) { notice ->
                    NoticeCard(
                        notice = notice,
                        date = notice.createdAt.toNoticeListDate(listDatePattern, locale = locale),
                        isExpanded = notice.id in state.expandedNoticeIds,
                        onClick = {
                            onIntent(NoticeListContract.Intent.NoticeTapped(notice.id))
                        },
                    )
                }
            }
        }
    }
}

@Composable
private fun NoticeEmptyState(
    title: String,
    description: String,
    modifier: Modifier = Modifier,
    actionLabel: String? = null,
    onAction: (() -> Unit)? = null,
) {
    val colors = UntangleTheme.colors
    val dimens = UntangleTheme.dimens
    val typography = UntangleTheme.typography

    Column(
        modifier = modifier
            .fillMaxSize()
            .navigationBarsPadding()
            .padding(horizontal = dimens.space16),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        UntangleIconCircle(size = dimens.space16) {
            Icon(
                imageVector = UntangleIcons.Megaphone,
                contentDescription = null,
                modifier = Modifier.size(dimens.space7),
            )
        }
        Spacer(Modifier.size(dimens.space4))
        Text(
            text = title,
            style = typography.subtitle1,
            color = colors.label.normal,
            textAlign = TextAlign.Center,
        )
        Spacer(Modifier.size(dimens.space1))
        Text(
            text = description,
            style = typography.body4,
            color = colors.label.alternative,
            textAlign = TextAlign.Center,
            modifier = Modifier.fillMaxWidth(),
        )
        if (actionLabel != null && onAction != null) {
            Spacer(Modifier.size(dimens.space6))
            UntangleButton(
                text = actionLabel,
                onClick = onAction,
                role = UntangleButtonRole.Secondary,
                size = UntangleButtonSize.Medium,
            )
        }
    }
}

@Preview(showBackground = true, backgroundColor = 0xFFF9F9FB)
@Composable
private fun NoticeListEmptyPreview() {
    UntangleTheme {
        NoticeListScreen(
            state = NoticeListContract.State(
                loadState = NoticeListContract.LoadState.Success,
            ),
            onIntent = {},
        )
    }
}
