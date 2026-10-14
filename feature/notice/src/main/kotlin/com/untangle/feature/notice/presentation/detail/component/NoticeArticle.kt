package com.untangle.feature.notice.presentation.detail.component

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import com.untangle.core.designsystem.theme.UntangleTheme
import com.untangle.feature.notice.R
import com.untangle.feature.notice.domain.model.Notice
import com.untangle.feature.notice.presentation.toNoticeDetailDate

@Composable
internal fun NoticeArticle(
    notice: Notice,
    modifier: Modifier = Modifier,
) {
    val dimens = UntangleTheme.dimens
    Column(
        modifier = modifier
            .fillMaxWidth()
            .navigationBarsPadding()
            .verticalScroll(rememberScrollState())
            .padding(
                start = dimens.gutter,
                top = dimens.space3,
                end = dimens.gutter,
                bottom = dimens.space6,
            ),
    ) {
        Text(
            text = notice.createdAt.toNoticeDetailDate(
                pattern = stringResource(R.string.notice_detail_date_pattern),
            ),
            style = UntangleTheme.typography.caption1,
            color = UntangleTheme.colors.label.alternative,
        )
        Spacer(Modifier.height(dimens.space1))
        Text(
            text = notice.title,
            style = UntangleTheme.typography.title2,
            color = UntangleTheme.colors.label.strong,
        )
        Spacer(Modifier.height(dimens.space5))
        HorizontalDivider(
            thickness = DIVIDER_THICKNESS,
            color = UntangleTheme.colors.line.light,
        )
        Spacer(Modifier.height(dimens.space5))
        val imageUrl = notice.imageUrl
        if (imageUrl != null) {
            NoticeImage(imageUrl = imageUrl)
        }
        Text(
            text = notice.body,
            style = UntangleTheme.typography.body2,
            color = UntangleTheme.colors.label.normal,
        )
    }
}

@Composable
private fun NoticeImage(
    imageUrl: String,
) {
    var isVisible by remember(imageUrl) { mutableStateOf(true) }
    if (!isVisible) return

    val shape = UntangleTheme.shapes.lg
    AsyncImage(
        model = imageUrl,
        contentDescription = null,
        modifier = Modifier
            .fillMaxWidth()
            .height(IMAGE_HEIGHT)
            .clip(shape)
            .background(UntangleTheme.colors.background.lightViolet, shape)
            .testTag(NOTICE_IMAGE_TAG),
        contentScale = ContentScale.Crop,
        onError = { isVisible = false },
    )
    Spacer(Modifier.height(UntangleTheme.dimens.space5))
}

private val DIVIDER_THICKNESS = 1.dp
private val IMAGE_HEIGHT = 200.dp
private const val NOTICE_IMAGE_TAG = "notice_image"
