package com.untangle.feature.todo.presentation.archive

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import com.untangle.core.designsystem.icon.UntangleIcons
import com.untangle.core.designsystem.theme.UntangleTheme
import com.untangle.core.ui.component.UntangleEmptyState
import com.untangle.core.ui.component.UntangleLoadingState
import com.untangle.core.ui.component.UntangleScreenHeader
import com.untangle.feature.todo.R
import com.untangle.feature.todo.presentation.component.TodoCard

/** Stateless 보관함 화면 — 본문은 로딩/빈/목록 3분기, 보관 카드는 탭으로 복원. */
@Composable
internal fun ArchiveScreen(
    state: ArchiveContract.State,
    onIntent: (ArchiveContract.Intent) -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = UntangleTheme.colors
    val dimens = UntangleTheme.dimens

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(colors.background.gray),
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding(),
        ) {
            UntangleScreenHeader(
                title = stringResource(R.string.todo_archive_title),
                onBack = { onIntent(ArchiveContract.Intent.Back) },
            )

            val bodyModifier = Modifier
                .fillMaxWidth()
                .weight(1f)
            when {
                state.isLoading -> UntangleLoadingState(modifier = bodyModifier)
                state.isEmpty -> UntangleEmptyState(
                    icon = UntangleIcons.Box,
                    title = stringResource(R.string.todo_archive_empty_title),
                    description = stringResource(R.string.todo_archive_empty_description),
                    modifier = bodyModifier,
                    useMascot = false,
                )

                else -> LazyColumn(
                    modifier = bodyModifier,
                    contentPadding = PaddingValues(
                        start = dimens.gutter,
                        end = dimens.gutter,
                        top = dimens.space2,
                        bottom = dimens.space7,
                    ),
                ) {
                    items(items = state.archived, key = { it.id }) { todo ->
                        TodoCard(
                            todo = todo,
                            onCardClick = { onIntent(ArchiveContract.Intent.Restore(todo)) },
                            modifier = Modifier.padding(bottom = dimens.space2),
                        )
                    }
                }
            }
        }
    }
}
