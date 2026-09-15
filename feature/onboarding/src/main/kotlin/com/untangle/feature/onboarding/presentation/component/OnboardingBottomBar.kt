package com.untangle.feature.onboarding.presentation.component

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.untangle.core.designsystem.theme.UntangleTheme
import com.untangle.core.ui.component.UntangleInputBar
import com.untangle.feature.onboarding.R
import com.untangle.feature.onboarding.presentation.contract.OnboardingContract

/** 스트립에 배경을 두지 않는다 — 흰 블록이 바로 위 AI 고지까지 감싸 "고지가 입력바에 묶였다"로 읽힌다. */
@Composable
internal fun OnboardingInputStrip(
    state: OnboardingContract.State,
    onIntent: (OnboardingContract.Intent) -> Unit,
) {
    UntangleInputBar(
        onSend = { onIntent(OnboardingContract.Intent.SendTurn(it)) },
        placeholder = stringResource(
            if (state.picksVisible) {
                R.string.onboarding_input_placeholder_split_pick
            } else {
                R.string.onboarding_input_placeholder_default
            },
        ),
        maxLines = 4,
        enabled = state.inputEnabled,
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 14.dp),
    )
}

/** 선택지는 전사가 아니라 입력바 위 고정 패널이다 — 스크롤백을 따라 흘러가면 답할 자리를 잃는다. */
@Composable
internal fun SplitOptionsPanel(
    options: List<String>,
    bottomSpace: Dp,
    onSelect: (String) -> Unit,
) {
    Column(
        verticalArrangement = Arrangement.spacedBy(12.dp),
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = UntangleTheme.dimens.gutter)
            // 첫 pill이 방금 온 질문 버블에 바싹 붙으면 무엇을 묻는지가 먼저 읽히지 않는다.
            .padding(top = UntangleTheme.dimens.space5, bottom = 8.dp + bottomSpace),
    ) {
        options.forEach { option ->
            ChoicePill(label = option, onClick = { onSelect(option) })
        }
    }
}

/** 탭 = 즉시 전송이라 pressed 하이라이트는 순간 피드백일 뿐 선택 상태가 아니다. */
@Composable
private fun ChoicePill(
    label: String,
    onClick: () -> Unit,
) {
    val colors = UntangleTheme.colors
    val shape = UntangleTheme.shapes.pill
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    Box(
        contentAlignment = Alignment.CenterStart,
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 56.dp)
            .clip(shape)
            .background(if (pressed) colors.background.lightViolet else colors.background.basic)
            .border(
                width = UntangleTheme.dimens.hairline,
                color = if (pressed) colors.primary.normal else colors.primary.light,
                shape = shape,
            )
            .clickable(
                interactionSource = interaction,
                indication = null,
                role = Role.Button,
                onClick = onClick,
            )
            .padding(horizontal = UntangleTheme.dimens.gutter, vertical = 18.dp),
    ) {
        Text(
            text = label,
            style = UntangleTheme.typography.label1,
            color = colors.label.strong,
        )
    }
}
