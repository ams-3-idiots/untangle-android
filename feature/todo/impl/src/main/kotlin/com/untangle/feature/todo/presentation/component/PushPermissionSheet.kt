package com.untangle.feature.todo.presentation.component

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import com.untangle.core.designsystem.component.UntangleBottomSheet
import com.untangle.core.designsystem.component.UntangleButton
import com.untangle.core.designsystem.component.UntangleButtonRole
import com.untangle.core.designsystem.component.UntangleButtonStyle
import com.untangle.core.designsystem.theme.UntangleTheme
import com.untangle.feature.todo.R

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun PushPermissionSheet(
    onAccept: () -> Unit,
    onDecline: () -> Unit,
) {
    val dimens = UntangleTheme.dimens
    val colors = UntangleTheme.colors
    val typography = UntangleTheme.typography
    // 바깥 탭·뒤로 가기도 "다음에 할게요"다 — 답하지 않고 닫힌 시트를 다음 진입에 또 띄우지 않는다.
    UntangleBottomSheet(
        onDismissRequest = onDecline,
        showDragHandle = false,
        contentPadding = PaddingValues(
            start = dimens.gutter,
            end = dimens.gutter,
            top = dimens.space8,
            bottom = dimens.space7,
        ),
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(dimens.space4)) {
            Text(
                text = stringResource(R.string.todo_push_permission_title),
                style = typography.title2,
                color = colors.label.strong,
            )
            BenefitCard(
                title = stringResource(R.string.todo_push_permission_reminder_title),
                body = stringResource(R.string.todo_push_permission_reminder_body),
            )
            BenefitCard(
                title = stringResource(R.string.todo_push_permission_marketing_title),
                body = stringResource(R.string.todo_push_permission_marketing_body),
            )
            // ponytail: 약관 본문 URL이 아직 없어 누를 수 없다 — 법적 고지 문구가 정해지면 링크를 잇는다.
            Text(
                text = stringResource(R.string.todo_push_permission_terms),
                style = typography.caption1,
                color = colors.label.alternative,
                textDecoration = TextDecoration.Underline,
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth(),
            )
            UntangleButton(
                text = stringResource(R.string.todo_push_permission_accept),
                onClick = onAccept,
                modifier = Modifier.fillMaxWidth(),
            )
            UntangleButton(
                text = stringResource(R.string.todo_push_permission_later),
                onClick = onDecline,
                style = UntangleButtonStyle.Text,
                role = UntangleButtonRole.Assistive,
                modifier = Modifier.align(Alignment.CenterHorizontally),
            )
        }
    }
}

@Composable
private fun BenefitCard(title: String, body: String) {
    val colors = UntangleTheme.colors
    Column(
        verticalArrangement = Arrangement.spacedBy(UntangleTheme.dimens.space1),
        modifier = Modifier
            .fillMaxWidth()
            .clip(UntangleTheme.shapes.md)
            .background(colors.background.gray)
            .padding(horizontal = UntangleTheme.dimens.space5, vertical = UntangleTheme.dimens.space4),
    ) {
        Text(text = title, style = UntangleTheme.typography.subtitle1, color = colors.label.strong)
        Text(text = body, style = UntangleTheme.typography.body3, color = colors.label.neutral)
    }
}
