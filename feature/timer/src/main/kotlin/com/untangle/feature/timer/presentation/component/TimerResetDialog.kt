package com.untangle.feature.timer.presentation.component

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.untangle.core.designsystem.theme.UntangleTheme
import com.untangle.feature.timer.R

private val BUTTON_HEIGHT = 48.dp

@Composable
internal fun TimerResetDialog(
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
) {
    // 창을 전체 폭으로 열고 좌우 여백을 카드가 정한다 — 플랫폼 기본 폭은 기기마다 다르다.
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        TimerResetDialogCard(onConfirm = onConfirm, onDismiss = onDismiss)
    }
}

@Composable
private fun TimerResetDialogCard(
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier
            .padding(horizontal = UntangleTheme.dimens.space6)
            .fillMaxWidth()
            .clip(UntangleTheme.shapes.card)
            .background(UntangleTheme.colors.background.basic)
            .padding(UntangleTheme.dimens.space6),
    ) {
        Text(
            text = stringResource(R.string.timer_reset_dialog_title),
            style = UntangleTheme.typography.title2,
            color = UntangleTheme.colors.label.strong,
        )
        Spacer(Modifier.height(UntangleTheme.dimens.space2))
        Text(
            text = stringResource(R.string.timer_reset_dialog_body),
            style = UntangleTheme.typography.body4,
            color = UntangleTheme.colors.label.neutral,
        )
        Spacer(Modifier.height(UntangleTheme.dimens.space6))
        Row(
            horizontalArrangement = Arrangement.spacedBy(UntangleTheme.dimens.space2),
            modifier = Modifier.fillMaxWidth(),
        ) {
            TimerActionButton(
                text = stringResource(R.string.timer_reset_dialog_keep_button),
                onClick = onDismiss,
                background = UntangleTheme.colors.background.basic,
                contentColor = UntangleTheme.colors.label.neutral,
                textStyle = UntangleTheme.typography.button1,
                border = BorderStroke(
                    UntangleTheme.dimens.hairline,
                    UntangleTheme.colors.label.disable,
                ),
                modifier = Modifier
                    .weight(1f)
                    .height(BUTTON_HEIGHT),
            )
            TimerActionButton(
                text = stringResource(R.string.timer_reset_button),
                onClick = onConfirm,
                background = UntangleTheme.colors.primary.strong,
                contentColor = UntangleTheme.colors.staticWhite,
                textStyle = UntangleTheme.typography.button1,
                modifier = Modifier
                    .weight(1f)
                    .height(BUTTON_HEIGHT),
            )
        }
    }
}

@Preview(showBackground = true)
@Composable
private fun TimerResetDialogPreview() {
    UntangleTheme {
        TimerResetDialogCard(
            onConfirm = {},
            onDismiss = {},
            modifier = Modifier
                .width(390.dp)
                .background(UntangleTheme.colors.background.gray),
        )
    }
}
