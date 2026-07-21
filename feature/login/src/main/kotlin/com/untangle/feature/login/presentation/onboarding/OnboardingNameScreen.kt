package com.untangle.feature.login.presentation.onboarding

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
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.untangle.core.designsystem.component.TangleFace
import com.untangle.core.designsystem.component.UntangleIconButton
import com.untangle.core.designsystem.component.UntangleIconButtonStyle
import com.untangle.core.designsystem.component.UntangleTextField
import com.untangle.core.designsystem.component.pressScaleClickable
import com.untangle.core.designsystem.icon.UntangleIcons
import com.untangle.core.designsystem.theme.UntangleTheme

/**
 * Stateless 온보딩 이름 입력 화면(#129) — 로그인 화면과 같은 시각 계열(전면 background.basic +
 * 원형 탱글 마스코트 히어로 축소판). 좌상단 뒤로가기는 로그아웃(이름 저장 전 이탈), 하단 [확인]은
 * trim 후 빈 값이면 비활성.
 */
@Composable
internal fun OnboardingNameScreen(
    state: OnboardingContract.State,
    onNameChange: (String) -> Unit,
    onConfirm: () -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier
            .fillMaxSize()
            .systemBarsPadding()
            .imePadding()
            .padding(horizontal = UntangleTheme.dimens.gutter),
    ) {
        UntangleIconButton(
            icon = UntangleIcons.ArrowLeft,
            onClick = onBack,
            contentDescription = "뒤로가기",
            style = UntangleIconButtonStyle.Plain,
            size = BACK_TOUCH_TARGET,
            modifier = Modifier.padding(top = UntangleTheme.dimens.space2),
        )

        // 디자인 정본은 톱-얼라인 스택(마스코트→제목→필드→[확인]이 상단에 붙음) — 세로 중앙 정렬 아님.
        Column(
            modifier = Modifier.fillMaxWidth(),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Spacer(Modifier.height(UntangleTheme.dimens.space5))

            // 로그인 히어로와 동일한 원형 클립 + 페리윙클 글로우 처리를 축소 지름으로(LoginScreen 참고).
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
                text = "이름을 알려주세요!",
                style = UntangleTheme.typography.title1,
                color = UntangleTheme.colors.label.strong,
                textAlign = TextAlign.Center,
            )
            Spacer(Modifier.height(UntangleTheme.dimens.space7))
            UntangleTextField(
                value = state.name,
                onValueChange = onNameChange,
                placeholder = "예: 김영희",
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
                text = "확인",
                onClick = onConfirm,
                enabled = state.canConfirm,
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
}

/**
 * 전폭 [확인] — [com.untangle.core.designsystem.component.UntangleButton] Solid·Primary·Large
 * 형상(pill·56dp·button1)에 비활성 시각(label.disable 배경)을 더한 화면 전용 버튼. 아톰엔 비활성
 * 색 스펙이 없어 chat CardSaveButton 선례를 따른다(토큰 조합, raw 색 없음).
 */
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

/** 히어로 마스코트 지름 — 로그인 화면 히어로의 온보딩 축소판(대응 dimens 슬롯 없음). */
private val MASCOT_SIZE = 110.dp

/** 뒤로가기 터치 타깃(44dp — 접근성 최소 크기). */
private val BACK_TOUCH_TARGET = 44.dp

/** 입력 필드 높이 — 디자인 정본 58dp(대응 dimens 슬롯 없음). */
private val FIELD_HEIGHT = 58.dp

/** [확인] 버튼 높이 — UntangleButton Large와 동일한 56dp. */
private val CONFIRM_HEIGHT = 56.dp

@Preview(showBackground = true)
@Composable
private fun OnboardingNameScreenPreview() {
    UntangleTheme {
        OnboardingNameScreen(
            state = OnboardingContract.State(),
            onNameChange = {},
            onConfirm = {},
            onBack = {},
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
            onBack = {},
        )
    }
}
