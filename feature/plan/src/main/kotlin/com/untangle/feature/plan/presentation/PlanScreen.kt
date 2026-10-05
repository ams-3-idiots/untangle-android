package com.untangle.feature.plan.presentation

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.sp
import com.untangle.core.designsystem.component.UntangleHeaderActionButton
import com.untangle.core.designsystem.icon.UntangleIcons
import com.untangle.core.designsystem.theme.UntangleTheme
import com.untangle.feature.plan.R
import com.untangle.feature.plan.presentation.component.DayTimeline
import com.untangle.feature.plan.presentation.component.PlanAddSheet

@Composable
internal fun PlanScreen(
    state: PlanContract.State,
    onIntent: (PlanContract.Intent) -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = UntangleTheme.colors
    val dimens = UntangleTheme.dimens

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(colors.background.gray)
            .statusBarsPadding(),
    ) {
        Row(
            verticalAlignment = Alignment.Top,
            modifier = Modifier.fillMaxWidth().padding(end = dimens.gutter),
        ) {
            Text(
                text = stringResource(R.string.plan_title),
                style = UntangleTheme.typography.title1.copy(fontSize = 28.sp),
                color = colors.label.strong,
                modifier = Modifier
                    .weight(1f)
                    .padding(start = dimens.space6, top = dimens.space3),
            )
            UntangleHeaderActionButton(
                icon = UntangleIcons.Plus,
                contentDescription = stringResource(R.string.plan_header_cd_add),
                onClick = { onIntent(PlanContract.Intent.OpenAdd) },
                modifier = Modifier.padding(top = dimens.space3),
            )
        }
        DayTimeline(
            state = state,
            onIntent = onIntent,
            modifier = Modifier
                .weight(1f)
                .padding(top = dimens.space3),
        )
    }

    state.add?.let { add ->
        PlanAddSheet(
            add = add,
            onMinutesChange = { onIntent(PlanContract.Intent.ChangeAddMinutes(it)) },
            onScheduleConfirm = { day, time -> onIntent(PlanContract.Intent.ConfirmAddSchedule(day, time)) },
            onSubmit = { title, memo -> onIntent(PlanContract.Intent.SubmitAdd(title, memo)) },
            onDismiss = { onIntent(PlanContract.Intent.CloseAdd) },
        )
    }
}
