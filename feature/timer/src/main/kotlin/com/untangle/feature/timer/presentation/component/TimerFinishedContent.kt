package com.untangle.feature.timer.presentation.component

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.untangle.core.designsystem.component.UntangleIconCircle
import com.untangle.core.designsystem.icon.UntangleIcons
import com.untangle.core.designsystem.theme.UntangleTheme
import com.untangle.feature.timer.R

private val BOTTOM_GAP = 112.dp
private val HALO_SIZE = 160.dp
private val HALO_ICON_SIZE = 72.dp

private val HALO_GAP = 67.dp

private val PRIMARY_ACTION_HEIGHT = 54.dp
private val SECONDARY_ACTION_HEIGHT = 52.dp
private val TEXT_ACTION_HEIGHT = 48.dp

@Composable
internal fun TimerFinishedContent(
    plannedMinutes: Int,
    title: String,
    onComplete: () -> Unit,
    onExtend: () -> Unit,
    onBreak: () -> Unit,
    onFinish: () -> Unit,
    modifier: Modifier = Modifier,
) {
    BoxWithConstraints(modifier = modifier.fillMaxWidth()) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .heightIn(min = maxHeight)
                .padding(
                    start = UntangleTheme.dimens.gutter,
                    end = UntangleTheme.dimens.gutter,
                    bottom = BOTTOM_GAP,
                ),
        ) {
            Spacer(Modifier.height(HALO_GAP))
            UntangleIconCircle(
                backgroundColor = UntangleTheme.colors.background.lightViolet,
                contentColor = UntangleTheme.colors.primary.strong,
                size = HALO_SIZE,
            ) {
                Icon(
                    imageVector = UntangleIcons.Check,
                    contentDescription = null,
                    modifier = Modifier.size(HALO_ICON_SIZE),
                )
            }

            Spacer(Modifier.height(UntangleTheme.dimens.space6))
            Text(
                text = stringResource(R.string.timer_finished_title, plannedMinutes),
                style = UntangleTheme.typography.title1,
                color = UntangleTheme.colors.label.strong,
                textAlign = TextAlign.Center,
            )
            Spacer(Modifier.height(UntangleTheme.dimens.space2))
            Text(
                text = stringResource(R.string.timer_finished_question, title),
                style = UntangleTheme.typography.body2,
                color = UntangleTheme.colors.label.neutral,
                textAlign = TextAlign.Center,
            )

            Spacer(Modifier.weight(1f))
            TimerActionButton(
                text = stringResource(R.string.timer_complete_button),
                onClick = onComplete,
                background = UntangleTheme.colors.primary.strong,
                contentColor = UntangleTheme.colors.staticWhite,
                textStyle = UntangleTheme.typography.button1,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(PRIMARY_ACTION_HEIGHT),
            )
            Spacer(Modifier.height(UntangleTheme.dimens.space3))
            Row(
                horizontalArrangement = Arrangement.spacedBy(UntangleTheme.dimens.space3),
                modifier = Modifier.fillMaxWidth(),
            ) {
                TimerActionButton(
                    text = stringResource(R.string.timer_extend_button),
                    onClick = onExtend,
                    background = UntangleTheme.colors.background.basic,
                    contentColor = UntangleTheme.colors.label.neutral,
                    textStyle = UntangleTheme.typography.button1,
                    border = BorderStroke(
                        UntangleTheme.dimens.hairline,
                        UntangleTheme.colors.label.disable,
                    ),
                    modifier = Modifier
                        .weight(1f)
                        .height(SECONDARY_ACTION_HEIGHT),
                )
                TimerActionButton(
                    text = stringResource(R.string.timer_break_button),
                    onClick = onBreak,
                    background = UntangleTheme.colors.background.basic,
                    contentColor = UntangleTheme.colors.label.neutral,
                    textStyle = UntangleTheme.typography.button1,
                    border = BorderStroke(
                        UntangleTheme.dimens.hairline,
                        UntangleTheme.colors.label.disable,
                    ),
                    modifier = Modifier
                        .weight(1f)
                        .height(SECONDARY_ACTION_HEIGHT),
                )
            }
            Spacer(Modifier.height(UntangleTheme.dimens.space5))
            TimerActionButton(
                text = stringResource(R.string.timer_finish_button),
                onClick = onFinish,
                background = Color.Transparent,
                contentColor = UntangleTheme.colors.label.neutral,
                textStyle = UntangleTheme.typography.label1,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(TEXT_ACTION_HEIGHT),
            )
        }
    }
}

@Preview(showBackground = true)
@Composable
private fun TimerFinishedContentPreview() {
    UntangleTheme {
        TimerFinishedContent(
            plannedMinutes = 25,
            title = "보고서 쓰기",
            onComplete = {},
            onExtend = {},
            onBreak = {},
            onFinish = {},
            modifier = Modifier
                .background(UntangleTheme.colors.background.gray)
                .height(680.dp),
        )
    }
}
