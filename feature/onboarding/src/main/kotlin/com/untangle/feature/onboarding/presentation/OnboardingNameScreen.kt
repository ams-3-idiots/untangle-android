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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.TextFieldValue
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
    onExit: () -> Unit,
    modifier: Modifier = Modifier,
) {
    // IME 조합 범위는 이 화면이 든다 — ViewModel로 올라가는 값은 평문이라 조합 상태를 실을 수
    // 없다. 시드는 진입 시 한 번이고, 저장 성공·종료로 State가 비워지는 시점엔 이 화면도 함께
    // 컴포지션을 떠난다(다음 진입은 빈 State로 다시 시드).
    var nameField by remember { mutableStateOf(TextFieldValue(state.name)) }

    val focusManager = LocalFocusManager.current
    val keyboardController = LocalSoftwareKeyboardController.current
    val dismissKeyboard: () -> Unit = {
        keyboardController?.hide()
        focusManager.clearFocus(force = true)
    }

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

            // TangleFace는 정사각형을 채우므로 원형 클립은 호출부 몫이다.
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
                value = nameField,
                onValueChange = {
                    nameField = it
                    onNameChange(it.text)
                },
                placeholder = stringResource(R.string.onboarding_name_placeholder),
                textStyle = UntangleTheme.typography.body1,
                shape = UntangleTheme.shapes.lg,
                backgroundColor = UntangleTheme.colors.background.basic,
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                // onDone 지정 시 Compose 기본 Done 동작(키보드 숨김)이 대체되어 실행되지 않는다 — 직접 내린다.
                keyboardActions = KeyboardActions(
                    onDone = {
                        if (state.canConfirm) {
                            dismissKeyboard()
                            onConfirm()
                        }
                    },
                ),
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
                onClick = {
                    dismissKeyboard()
                    onConfirm()
                },
                enabled = state.canConfirm,
                modifier = Modifier.fillMaxWidth(),
            )

            // 유일한 이탈 수단이라 확인 모달로 한 겹 더 막지 않는다(뜻을 감춘 어포던스가 이 화면의
            // 뒤로가기를 없앤 원인이라 라벨도 결과를 그대로 말한다).
            if (state.canExit) {
                Spacer(Modifier.height(UntangleTheme.dimens.space5))
                Text(
                    text = stringResource(R.string.onboarding_name_save_failure_hint),
                    style = UntangleTheme.typography.caption1,
                    color = UntangleTheme.colors.label.neutral,
                    textAlign = TextAlign.Center,
                )
                Spacer(Modifier.height(UntangleTheme.dimens.space1))
                UntangleButton(
                    text = stringResource(R.string.onboarding_name_restart),
                    onClick = onExit,
                    style = UntangleButtonStyle.Text,
                    role = UntangleButtonRole.Assistive,
                    size = UntangleButtonSize.Small,
                )
            }
        }
    }
}

// 아톰에 비활성 색 스펙이 없어 UntangleButton Solid·Primary·Large 형상을 토큰으로 조합한다.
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

private val MASCOT_SIZE = 110.dp

/** 뒤로가기 버튼이 있던 자리 — 제거 후에도 정본 스택 위치를 유지한다(iOS 형상 1:1). */
private val BACK_RESERVE = 44.dp

private val FIELD_HEIGHT = 58.dp

private val CONFIRM_HEIGHT = 56.dp

@Preview(showBackground = true)
@Composable
private fun OnboardingNameScreenPreview() {
    UntangleTheme {
        OnboardingNameScreen(
            state = OnboardingContract.State(),
            onNameChange = {},
            onConfirm = {},
            onExit = {},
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
            onExit = {},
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
            onExit = {},
        )
    }
}
