package com.untangle.feature.plan.presentation.component

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.stringResource
import com.untangle.core.designsystem.icon.UntangleIcons
import com.untangle.core.designsystem.theme.UntangleTheme
import com.untangle.core.ui.component.AddTaskSheet
import com.untangle.core.ui.component.AttributeChip
import com.untangle.core.ui.component.DateSheet
import com.untangle.core.ui.component.clockLabel
import com.untangle.feature.plan.R
import com.untangle.feature.plan.presentation.contract.state.PlanAddUiState
import com.untangle.feature.plan.presentation.util.RelativeDay
import com.untangle.feature.plan.presentation.util.relativeDay
import java.time.LocalDate
import java.time.LocalTime

@Composable
internal fun PlanAddSheet(
    add: PlanAddUiState,
    onMinutesChange: (Int?) -> Unit,
    onScheduleConfirm: (LocalDate?, LocalTime?, Int?) -> Unit,
    onSubmit: (title: String, memo: String?) -> Unit,
    onDismiss: () -> Unit,
) {
    var dateSheetOpen by rememberSaveable { mutableStateOf(false) }

    AddTaskSheet(
        minutes = add.estimatedMinutes,
        onMinutesChange = onMinutesChange,
        onSubmit = onSubmit,
        onDismiss = onDismiss,
        showSubmitButton = true,
        leadingChip = {
            val keyboard = LocalSoftwareKeyboardController.current
            val focusManager = LocalFocusManager.current
            AttributeChip(
                label = dayChipLabel(add),
                icon = UntangleIcons.Calendar,
                onClick = {
                    keyboard?.hide()
                    focusManager.clearFocus(force = true)
                    dateSheetOpen = true
                },
                background = UntangleTheme.colors.background.gray,
                contentColor = UntangleTheme.colors.label.neutral,
                textStyle = UntangleTheme.typography.label1,
            )
        },
        overlay = { refocusTitle ->
            if (dateSheetOpen) {
                val closeDateSheet = {
                    dateSheetOpen = false
                    refocusTitle()
                }
                DateSheet(
                    day = add.day,
                    startTime = add.startTime,
                    remindBeforeMinutes = add.remindBeforeMinutes,
                    today = add.today,
                    onConfirm = { day, time, remindBeforeMinutes ->
                        onScheduleConfirm(day, time, remindBeforeMinutes)
                        closeDateSheet()
                    },
                    onDismiss = closeDateSheet,
                    onClear = {
                        onScheduleConfirm(null, null, null)
                        closeDateSheet()
                    },
                )
            }
        },
    )
}

@Composable
internal fun dayLabel(day: LocalDate?, today: LocalDate): String {
    if (day == null) return stringResource(R.string.plan_day_none)
    return when (relativeDay(day, today)) {
        RelativeDay.YESTERDAY -> stringResource(R.string.plan_add_day_yesterday)
        RelativeDay.TODAY -> stringResource(R.string.plan_day_today)
        RelativeDay.TOMORROW -> stringResource(R.string.plan_add_day_tomorrow)
        null -> stringResource(R.string.plan_add_day_month_day, day.monthValue, day.dayOfMonth)
    }
}

@Composable
private fun dayChipLabel(add: PlanAddUiState): String {
    val day = dayLabel(add.day, add.today)
    val time = add.startTime ?: return day
    return stringResource(R.string.plan_add_day_with_time, day, clockLabel(time))
}
