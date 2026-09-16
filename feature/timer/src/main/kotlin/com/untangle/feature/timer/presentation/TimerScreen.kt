package com.untangle.feature.timer.presentation

import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import com.untangle.core.designsystem.theme.UntangleTheme
import com.untangle.feature.timer.R

@Composable
internal fun TimerScreen(taskId: String, onBack: () -> Unit) {
    Text(
        text = stringResource(R.string.timer_screen_title),
        style = UntangleTheme.typography.title2,
        color = UntangleTheme.colors.label.strong,
    )
}
