package com.untangle.feature.todo.presentation.component

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import com.untangle.core.designsystem.component.UntangleIconSize
import com.untangle.core.designsystem.component.UntangleToggle
import com.untangle.core.designsystem.icon.UntangleIcons
import com.untangle.core.designsystem.theme.UntangleTheme
import com.untangle.feature.todo.R
import java.time.LocalTime

// TODO(#688): 할 일 탭 수정 시트가 일정 줄을 쓰면 이 파일을 지운다.
/** Figma `Card/Attributes` `734:12256` — 수정 시트 속성 카드 아래의 알림 줄. 알림을 건 채 연 할 일에만 그린다(M-1). */
@Composable
internal fun SavedReminderRows(
    remindAt: LocalTime?,
    onToggle: (Boolean) -> Unit,
) {
    val colors = UntangleTheme.colors
    val dimens = UntangleTheme.dimens
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(dimens.hairline)
            .background(colors.line.light),
    )
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = dimens.space5, end = dimens.space4, top = dimens.space3, bottom = dimens.space3),
    ) {
        Text(
            text = stringResource(R.string.todo_reminder_label),
            style = UntangleTheme.typography.body1,
            color = colors.label.strong,
            modifier = Modifier.weight(1f),
        )
        UntangleToggle(checked = remindAt != null, onCheckedChange = onToggle)
    }
    if (remindAt == null) return
    // 정본 742:12310 — 시각 줄은 알림 줄 라벨보다 안으로 들어간다.
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = dimens.space10, end = dimens.space4, top = dimens.space1, bottom = dimens.space3),
    ) {
        Text(
            text = stringResource(R.string.todo_edit_reminder_time_label),
            style = UntangleTheme.typography.body3,
            color = colors.label.neutral,
            modifier = Modifier.weight(1f),
        )
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(dimens.space1),
            modifier = Modifier
                .clip(UntangleTheme.shapes.pill)
                .background(colors.background.darkgray)
                .padding(horizontal = dimens.space3, vertical = dimens.space2),
        ) {
            Icon(
                imageVector = UntangleIcons.Alarm,
                contentDescription = null,
                tint = colors.label.neutral,
                modifier = Modifier.size(UntangleIconSize.medium),
            )
            Text(
                text = reminderLabel(remindAt),
                style = UntangleTheme.typography.body3,
                color = colors.label.normal,
            )
        }
    }
}
