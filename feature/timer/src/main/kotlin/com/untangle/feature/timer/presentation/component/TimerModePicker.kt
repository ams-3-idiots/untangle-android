package com.untangle.feature.timer.presentation.component

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.untangle.core.designsystem.component.pressScaleClickable
import com.untangle.core.designsystem.theme.UntangleTheme
import com.untangle.feature.timer.R
import com.untangle.feature.timer.domain.model.TimerMode

private val PICKER_WIDTH = 158.dp
private val PICKER_HEIGHT = 44.dp
private val PICKER_PADDING = 4.dp

@Composable
internal fun TimerModePicker(
    mode: TimerMode,
    onPick: (TimerMode) -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier
            .size(width = PICKER_WIDTH, height = PICKER_HEIGHT)
            .background(UntangleTheme.colors.background.basic, UntangleTheme.shapes.pill)
            .padding(PICKER_PADDING),
    ) {
        TimerModeItem(
            label = stringResource(R.string.timer_mode_pomodoro),
            selected = mode == TimerMode.POMODORO,
            onClick = { onPick(TimerMode.POMODORO) },
        )
        TimerModeItem(
            label = stringResource(R.string.timer_mode_stopwatch),
            selected = mode == TimerMode.STOPWATCH,
            onClick = { onPick(TimerMode.STOPWATCH) },
        )
    }
}

@Composable
private fun RowScope.TimerModeItem(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
) {
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .weight(1f)
            .fillMaxHeight()
            .background(
                color = if (selected) UntangleTheme.colors.background.darkgray else Color.Transparent,
                shape = UntangleTheme.shapes.pill,
            )
            .pressScaleClickable(onClick = onClick),
    ) {
        Text(
            text = label,
            style = if (selected) UntangleTheme.typography.subtitle2 else UntangleTheme.typography.label1,
            color = if (selected) {
                UntangleTheme.colors.label.strong
            } else {
                UntangleTheme.colors.label.secondary
            },
        )
    }
}

@Preview(showBackground = true)
@Composable
private fun TimerModePickerPreview() {
    UntangleTheme {
        Box(modifier = Modifier.background(UntangleTheme.colors.background.gray)) {
            TimerModePicker(mode = TimerMode.STOPWATCH, onPick = {})
        }
    }
}
