package com.untangle.feature.todo.presentation.revisit

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.untangle.core.common.time.logicalToday
import com.untangle.core.designsystem.component.UntangleButton
import com.untangle.core.designsystem.component.UntangleButtonSize
import com.untangle.core.designsystem.theme.UntangleTheme
import com.untangle.core.ui.component.asString
import com.untangle.feature.todo.R
import com.untangle.feature.todo.domain.model.TaskStatus
import com.untangle.feature.todo.domain.model.Todo
import com.untangle.feature.todo.presentation.revisit.component.MemoryCard
import com.untangle.feature.todo.presentation.revisit.component.SuggestCard
import java.time.format.DateTimeFormatter
import java.util.Locale

private val ContentTopPadding = 14.dp

private val GreetingGap = 6.dp

@Composable
internal fun RevisitScreen(
    state: RevisitContract.State,
    onIntent: (RevisitContract.Intent) -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = UntangleTheme.colors
    val dimens = UntangleTheme.dimens
    val typography = UntangleTheme.typography

    val datePattern = stringResource(R.string.todo_date_pattern_month_day)
    // 하루 경계가 새벽 4시라 LocalDate.now()면 00:00~04:00에 하루 어긋난다.
    val date = remember(datePattern) {
        logicalToday().format(DateTimeFormatter.ofPattern(datePattern, Locale.KOREAN))
    }
    val todayLabel = stringResource(R.string.todo_revisit_date_today, date)

    Column(
        modifier = modifier
            .fillMaxSize()
            .statusBarsPadding()
            .navigationBarsPadding()
            .verticalScroll(rememberScrollState())
            .padding(
                start = dimens.space6,
                end = dimens.space6,
                top = ContentTopPadding,
                bottom = dimens.space5,
            ),
        verticalArrangement = Arrangement.spacedBy(dimens.space5),
    ) {
        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(GreetingGap),
        ) {
            Text(
                text = todayLabel,
                style = typography.body3,
                color = colors.label.neutral,
            )
            Text(
                text = stringResource(R.string.todo_revisit_greeting),
                style = typography.title1,
                color = colors.label.strong,
            )
        }

        MemoryCard(state = state)

        SuggestCard(text = state.suggestion.asString())

        UntangleButton(
            text = stringResource(R.string.todo_revisit_cta),
            onClick = { onIntent(RevisitContract.Intent.StartToday) },
            modifier = Modifier.fillMaxWidth(),
            size = UntangleButtonSize.Large,
        )
    }
}

@Preview(showBackground = true, backgroundColor = 0xFFF9F9FB, heightDp = 720)
@Composable
private fun RevisitScreenPreview() {
    UntangleTheme {
        Column(modifier = Modifier.background(UntangleTheme.colors.background.gray)) {
            RevisitScreen(
                state = RevisitContract.State(
                    phase = RevisitContract.State.Phase.Show,
                    entries = listOf(
                        previewTodo(id = "1", title = "발표 자료 만들기", status = TaskStatus.DONE),
                        previewTodo(id = "2", title = "팀플 자료 정리하기", status = TaskStatus.DONE),
                        previewTodo(id = "3", title = "엄마 생신 선물 고르기", status = TaskStatus.ACTIVE),
                    ),
                ),
                onIntent = {},
            )
        }
    }
}

private fun previewTodo(id: String, title: String, status: TaskStatus): Todo = Todo(
    id = id,
    title = title,
    status = status,
    estimatedMinutes = null,
    memo = null,
    remindAt = null,
    subtasks = emptyList(),
)
