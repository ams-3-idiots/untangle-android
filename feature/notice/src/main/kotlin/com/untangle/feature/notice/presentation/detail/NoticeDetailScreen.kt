package com.untangle.feature.notice.presentation.detail

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import com.untangle.core.designsystem.theme.UntangleTheme
import com.untangle.core.ui.component.UntangleScreenHeader
import com.untangle.feature.notice.R
import com.untangle.feature.notice.presentation.detail.component.NoticeArticle

@Composable
internal fun NoticeDetailScreen(
    state: NoticeDetailContract.State,
    onIntent: (NoticeDetailContract.Intent) -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(UntangleTheme.colors.background.basic)
            .statusBarsPadding(),
    ) {
        UntangleScreenHeader(
            title = stringResource(R.string.notice_screen_title),
            onBack = { onIntent(NoticeDetailContract.Intent.Back) },
        )
        state.notice?.let { notice ->
            NoticeArticle(
                notice = notice,
                modifier = Modifier.weight(1f),
            )
        }
    }
}
