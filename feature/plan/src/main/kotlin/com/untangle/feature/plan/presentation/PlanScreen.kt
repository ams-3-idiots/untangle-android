package com.untangle.feature.plan.presentation

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.sp
import com.untangle.core.designsystem.theme.UntangleTheme
import com.untangle.feature.plan.R

@Composable
internal fun PlanScreen(modifier: Modifier = Modifier) {
    val colors = UntangleTheme.colors
    val dimens = UntangleTheme.dimens

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(colors.background.gray)
            .statusBarsPadding(),
    ) {
        Text(
            text = stringResource(R.string.plan_title),
            style = UntangleTheme.typography.title1.copy(fontSize = 28.sp),
            color = colors.label.strong,
            modifier = Modifier.padding(start = dimens.space6, top = dimens.space3),
        )
    }
}
