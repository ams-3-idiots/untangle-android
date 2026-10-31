package com.untangle.feature.timer.presentation.component

import androidx.compose.foundation.background
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.LightMode
import androidx.compose.material.icons.outlined.LightMode
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.untangle.core.designsystem.component.UntangleIconCircle
import com.untangle.core.designsystem.component.pressScaleClickable
import com.untangle.core.designsystem.icon.UntangleIcons
import com.untangle.core.designsystem.theme.UntangleTheme
import com.untangle.feature.timer.R
import com.untangle.feature.timer.domain.model.TimerMode

private val CLOSE_BUTTON_SIZE = 44.dp
private val CLOSE_ICON_SIZE = 20.dp
private val COMPLETE_CHIP_WIDTH = 64.dp
private val COMPLETE_CHIP_HEIGHT = 40.dp

@Composable
internal fun TimerTopBar(
    isFinished: Boolean,
    isCompleteVisible: Boolean,
    mode: TimerMode?,
    /** null = 토글을 두지 않는 상태. */
    isKeepScreenOn: Boolean?,
    onClose: () -> Unit,
    onComplete: () -> Unit,
    onPickMode: (TimerMode) -> Unit,
    onToggleKeepScreenOn: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Box(
        modifier = modifier
            .fillMaxWidth()
            .padding(
                start = UntangleTheme.dimens.space5,
                end = UntangleTheme.dimens.space5,
                top = UntangleTheme.dimens.space4,
            ),
    ) {
        UntangleIconCircle(
            modifier = Modifier.pressScaleClickable(onClick = onClose),
            backgroundColor = UntangleTheme.colors.background.basic,
            contentColor = UntangleTheme.colors.label.strong,
            size = CLOSE_BUTTON_SIZE,
        ) {
            Icon(
                imageVector = UntangleIcons.X,
                contentDescription = stringResource(R.string.timer_cd_close),
                modifier = Modifier.size(CLOSE_ICON_SIZE),
            )
        }
        if (isFinished) {
            Text(
                text = stringResource(R.string.timer_finished_label),
                style = UntangleTheme.typography.caption1,
                color = UntangleTheme.colors.label.neutral,
                modifier = Modifier.align(Alignment.Center),
            )
        }
        // 완료 문구와 같은 가운데 자리 — 완료와 준비는 겹치지 않아 자리를 다투지 않는다.
        if (mode != null) {
            TimerModePicker(
                mode = mode,
                onPick = onPickMode,
                modifier = Modifier.align(Alignment.Center),
            )
        }
        Row(
            horizontalArrangement = Arrangement.spacedBy(UntangleTheme.dimens.space2),
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.align(Alignment.CenterEnd),
        ) {
            if (isKeepScreenOn != null) {
                UntangleIconCircle(
                    modifier = Modifier.toggleable(
                        value = isKeepScreenOn,
                        role = Role.Switch,
                        onValueChange = { onToggleKeepScreenOn() },
                    ),
                    backgroundColor = UntangleTheme.colors.background.basic,
                    contentColor = UntangleTheme.colors.label.strong,
                    size = COMPLETE_CHIP_HEIGHT,
                ) {
                    Icon(
                        imageVector = if (isKeepScreenOn) Icons.Filled.LightMode else Icons.Outlined.LightMode,
                        contentDescription = stringResource(R.string.timer_cd_keep_screen_on),
                        modifier = Modifier.size(CLOSE_ICON_SIZE),
                    )
                }
            }
            if (isCompleteVisible) {
                TimerActionButton(
                    text = stringResource(R.string.timer_done_button),
                    onClick = onComplete,
                    background = UntangleTheme.colors.background.lightViolet,
                    contentColor = UntangleTheme.colors.primary.strong,
                    textStyle = UntangleTheme.typography.subtitle2,
                    shape = UntangleTheme.shapes.pill,
                    modifier = Modifier.size(width = COMPLETE_CHIP_WIDTH, height = COMPLETE_CHIP_HEIGHT),
                )
            }
        }
    }
}

@Preview(showBackground = true)
@Composable
private fun TimerTopBarPreview() {
    UntangleTheme {
        Box(modifier = Modifier.background(UntangleTheme.colors.background.gray)) {
            TimerTopBar(
                isFinished = false,
                isCompleteVisible = true,
                mode = TimerMode.POMODORO,
                isKeepScreenOn = null,
                onClose = {},
                onComplete = {},
                onPickMode = {},
                onToggleKeepScreenOn = {},
            )
        }
    }
}

@Preview(showBackground = true)
@Composable
private fun TimerTopBarRunningPreview() {
    UntangleTheme {
        Box(modifier = Modifier.background(UntangleTheme.colors.background.gray)) {
            TimerTopBar(
                isFinished = false,
                isCompleteVisible = true,
                mode = null,
                isKeepScreenOn = true,
                onClose = {},
                onComplete = {},
                onPickMode = {},
                onToggleKeepScreenOn = {},
            )
        }
    }
}

@Preview(showBackground = true)
@Composable
private fun TimerTopBarFinishedPreview() {
    UntangleTheme {
        Box(modifier = Modifier.background(UntangleTheme.colors.background.gray)) {
            TimerTopBar(
                isFinished = true,
                isCompleteVisible = false,
                mode = null,
                isKeepScreenOn = null,
                onClose = {},
                onComplete = {},
                onPickMode = {},
                onToggleKeepScreenOn = {},
            )
        }
    }
}
