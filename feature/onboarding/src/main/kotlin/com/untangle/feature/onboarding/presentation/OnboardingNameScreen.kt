package com.untangle.feature.onboarding.presentation

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.untangle.core.designsystem.component.TangleFace
import com.untangle.core.designsystem.component.UntangleButton
import com.untangle.core.designsystem.component.UntangleButtonRole
import com.untangle.core.designsystem.component.UntangleButtonSize
import com.untangle.core.designsystem.component.UntangleButtonStyle
import com.untangle.core.designsystem.component.UntangleTextField
import com.untangle.core.designsystem.component.pressScaleClickable
import com.untangle.core.designsystem.theme.UntangleTheme
import com.untangle.feature.onboarding.R

@Composable
internal fun OnboardingNameScreen(
    state: OnboardingContract.State,
    onNameChange: (String) -> Unit,
    onConfirm: () -> Unit,
    onSignOut: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier
            .fillMaxSize()
            .systemBarsPadding()
            .imePadding()
            .padding(horizontal = UntangleTheme.dimens.gutter),
    ) {
        Spacer(Modifier.height(UntangleTheme.dimens.space2 + BACK_RESERVE))

        // 디자인 정본은 톱-얼라인 스택 — 세로 중앙 정렬 아님.
        Column(
            modifier = Modifier.fillMaxWidth(),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Spacer(Modifier.height(UntangleTheme.dimens.space5))

            // TangleFace는 정사각형을 채우므로 원형 클립+글로우는 호출부 몫(LoginScreen 관례).
            TangleFace(
                eyesUp = true,
                modifier = Modifier
                    .shadow(
                        elevation = UntangleTheme.dimens.fabElevation,
                        shape = CircleShape,
                        spotColor = UntangleTheme.colors.primary.normal,
                        ambientColor = UntangleTheme.colors.primary.normal,
                    )
                    .clip(CircleShape),
                size = MASCOT_SIZE,
            )
            Spacer(Modifier.height(UntangleTheme.dimens.space7))
            Text(
                text = stringResource(R.string.onboarding_name_title),
                style = UntangleTheme.typography.title1,
                color = UntangleTheme.colors.label.strong,
                textAlign = TextAlign.Center,
            )
            Spacer(Modifier.height(UntangleTheme.dimens.space7))
            UntangleTextField(
                value = state.name,
                onValueChange = onNameChange,
                placeholder = stringResource(R.string.onboarding_name_placeholder),
                textStyle = UntangleTheme.typography.body1,
                shape = UntangleTheme.shapes.lg,
                backgroundColor = UntangleTheme.colors.background.basic,
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                keyboardActions = KeyboardActions(onDone = { if (state.canConfirm) onConfirm() }),
                enabled = !state.isSaving,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(FIELD_HEIGHT)
                    .border(
                        width = UntangleTheme.dimens.hairline,
                        color = UntangleTheme.colors.line.light,
                        shape = UntangleTheme.shapes.lg,
                    ),
            )
            Spacer(Modifier.height(UntangleTheme.dimens.space5))
            ConfirmButton(
                text = stringResource(R.string.onboarding_name_confirm),
                onClick = onConfirm,
                enabled = state.canConfirm,
                modifier = Modifier.fillMaxWidth(),
            )

            // 저장이 반복 실패하면 이 화면은 출구 없는 락이 된다 — 유일한 이탈 수단을 그때 연다.
            // 라벨이 곧 결과다: 로그아웃을 숨긴 어포던스가 오해를 샀던 자리라 뜻을 감추지 않고,
            // 저장된 것이 없어 잃을 것도 없으므로 확인 모달로 한 겹 더 막지 않는다.
            if (state.canSignOut) {
                Spacer(Modifier.height(UntangleTheme.dimens.space5))
                Text(
                    text = stringResource(R.string.onboarding_name_save_failure_hint),
                    style = UntangleTheme.typography.caption1,
                    color = UntangleTheme.colors.label.neutral,
                    textAlign = TextAlign.Center,
                )
                Spacer(Modifier.height(UntangleTheme.dimens.space1))
                UntangleButton(
                    text = stringResource(R.string.onboarding_name_sign_out),
                    onClick = onSignOut,
                    style = UntangleButtonStyle.Text,
                    role = UntangleButtonRole.Assistive,
                    size = UntangleButtonSize.Small,
                )
            }
        }
    }
}

// UntangleButton Solid·Primary·Large 형상 + 비활성 시각 — 아톰엔 비활성 색 스펙이 없어 토큰 조합(chat CardSaveButton 선례).
@Composable
private fun ConfirmButton(
    text: String,
    onClick: () -> Unit,
    enabled: Boolean,
    modifier: Modifier = Modifier,
) {
    val colors = UntangleTheme.colors
    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .height(CONFIRM_HEIGHT)
            .clip(UntangleTheme.shapes.pill)
            .background(if (enabled) colors.primary.normal else colors.label.disable)
            .pressScaleClickable(onClick = onClick, enabled = enabled),
    ) {
        Text(
            text = text,
            style = UntangleTheme.typography.button1,
            color = colors.staticWhite,
        )
    }
}

/** 히어로 마스코트 지름 — 대응 dimens 슬롯 없음(1회성). */
private val MASCOT_SIZE = 110.dp

/** 뒤로가기 버튼이 있던 자리 — 제거 후에도 정본 스택 위치를 유지한다(iOS 형상 1:1). */
private val BACK_RESERVE = 44.dp

/** 디자인 정본 58dp — 대응 dimens 슬롯 없음(1회성). */
private val FIELD_HEIGHT = 58.dp

/** UntangleButton Large와 동일. */
private val CONFIRM_HEIGHT = 56.dp

@Preview(showBackground = true)
@Composable
private fun OnboardingNameScreenPreview() {
    UntangleTheme {
        OnboardingNameScreen(
            state = OnboardingContract.State(),
            onNameChange = {},
            onConfirm = {},
            onSignOut = {},
        )
    }
}

@Preview(showBackground = true)
@Composable
private fun OnboardingNameScreenFilledPreview() {
    UntangleTheme {
        OnboardingNameScreen(
            state = OnboardingContract.State(name = "김영희"),
            onNameChange = {},
            onConfirm = {},
            onSignOut = {},
        )
    }
}

@Preview(showBackground = true)
@Composable
private fun OnboardingNameScreenEscapePreview() {
    UntangleTheme {
        OnboardingNameScreen(
            state = OnboardingContract.State(name = "김영희", saveFailures = 2),
            onNameChange = {},
            onConfirm = {},
            onSignOut = {},
        )
    }
}
