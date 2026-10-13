package com.untangle.core.designsystem.component

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.MutableTransitionState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.scaleIn
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.untangle.core.designsystem.R
import com.untangle.core.designsystem.theme.LocalUntangleColors
import com.untangle.core.designsystem.theme.UntangleTheme

/**
 * **디자인 정본 부재** — "[Design] UX-UI" Figma에 title/body/buttons 다이얼로그 컴포넌트가 없어
 * (Etc/Dialogue는 토스트 pill) 이 표면은 앱이 임의 설계한 임시안이다.
 * 디자이너 다이얼로그 도착 시 재정합(`docs/design/designer-token-mapping-confirmation.md`).
 *
 * @param dismissOnOutside `false`면 바깥 탭·뒤로가기를 무시한다 — 두 선택지가 서로 다른 결과를
 * 남기는 다이얼로그는 바깥 탭이 그중 하나로 읽혀선 안 된다.
 */
@Composable
fun UntangleDialog(
    title: String,
    onConfirm: () -> Unit,
    onDismissRequest: () -> Unit,
    modifier: Modifier = Modifier,
    text: String? = null,
    confirmLabel: String = stringResource(R.string.ds_dialog_confirm),
    dismissLabel: String? = stringResource(R.string.ds_dialog_dismiss),
    destructive: Boolean = false,
    dismissOnOutside: Boolean = true,
) {
    // 플랫폼 기본 폭은 기기·화면 크기마다 달라 좌우 여백이 들쭉날쭉하다 — 창을 전체 폭으로 열고
    // 여백을 이쪽에서 정한다.
    Dialog(
        onDismissRequest = onDismissRequest,
        properties = DialogProperties(
            usePlatformDefaultWidth = false,
            dismissOnBackPress = dismissOnOutside,
            dismissOnClickOutside = dismissOnOutside,
        ),
    ) {
        // 등장만 애니메이션한다 — 퇴장은 호출부가 `if (flag)`로 컴포저블을 걷어내며 Dialog
        // 윈도우째 사라져 그려질 틈이 없고, 주려면 아톰 시그니처가 바뀐다.
        val visible = remember { MutableTransitionState(false) }.apply { targetState = true }
        AnimatedVisibility(
            visibleState = visible,
            enter = fadeIn(tween(durationMillis = DIALOG_ENTER_MILLIS)) +
                scaleIn(tween(durationMillis = DIALOG_ENTER_MILLIS), initialScale = DIALOG_ENTER_SCALE),
            exit = ExitTransition.None,
        ) {
            UntangleDialogContent(
                title = title,
                onConfirm = onConfirm,
                onDismissRequest = onDismissRequest,
                modifier = modifier.padding(horizontal = UntangleTheme.dimens.space6),
                text = text,
                confirmLabel = confirmLabel,
                dismissLabel = dismissLabel,
                destructive = destructive,
            )
        }
    }
}

private const val DIALOG_ENTER_SCALE = 0.92f
private const val DIALOG_ENTER_MILLIS = 180

@Composable
private fun UntangleDialogContent(
    title: String,
    onConfirm: () -> Unit,
    onDismissRequest: () -> Unit,
    modifier: Modifier = Modifier,
    text: String? = null,
    confirmLabel: String = stringResource(R.string.ds_dialog_confirm),
    dismissLabel: String? = stringResource(R.string.ds_dialog_dismiss),
    destructive: Boolean = false,
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(UntangleTheme.shapes.card)
            .background(UntangleTheme.colors.background.basic)
            .padding(UntangleTheme.dimens.space6),
    ) {
        Text(
            text = title,
            color = UntangleTheme.colors.label.strong,
            style = UntangleTheme.typography.title3,
        )
        if (text != null) {
            Spacer(Modifier.height(UntangleTheme.dimens.space2))
            Text(
                text = text,
                color = UntangleTheme.colors.label.neutral,
                style = UntangleTheme.typography.body3,
            )
        }
        Spacer(Modifier.height(UntangleTheme.dimens.space6))
        Row(
            horizontalArrangement = Arrangement.spacedBy(UntangleTheme.dimens.space2),
            modifier = Modifier.align(Alignment.End),
        ) {
            if (dismissLabel != null) {
                UntangleButton(
                    text = dismissLabel,
                    onClick = onDismissRequest,
                    style = UntangleButtonStyle.Text,
                    role = UntangleButtonRole.Assistive,
                    size = UntangleButtonSize.Medium,
                )
            }
            val colors = UntangleTheme.colors
            val confirmColors = if (destructive) {
                // Solid/Primary 스펙이 `primary.normal` 배경이라, 이 서브트리에서만 normal을
                // 재지정해 danger fill을 얻는다. spec이 다른 슬롯으로 옮겨가면 함께 갱신할 것.
                colors.copy(primary = colors.primary.copy(normal = colors.priorityHigh.strong))
            } else {
                colors
            }
            CompositionLocalProvider(LocalUntangleColors provides confirmColors) {
                UntangleButton(
                    text = confirmLabel,
                    onClick = onConfirm,
                    size = UntangleButtonSize.Medium,
                )
            }
        }
    }
}

@Preview(showBackground = true, backgroundColor = 0xFFF9F9FB)
@Composable
private fun UntangleDialogPreview() {
    UntangleTheme {
        UntangleDialogContent(
            title = "담은 할 일이 없어요",
            onConfirm = {},
            onDismissRequest = {},
            text = "체크한 카드가 없으면 아무것도 저장되지 않아요. 이대로 닫을까요?",
            confirmLabel = "닫기",
            dismissLabel = "계속 편집",
        )
    }
}

@Preview(showBackground = true, backgroundColor = 0xFFF9F9FB)
@Composable
private fun UntangleDialogDestructivePreview() {
    UntangleTheme {
        UntangleDialogContent(
            title = "할 일을 삭제할까요?",
            onConfirm = {},
            onDismissRequest = {},
            text = "삭제한 할 일은 되돌릴 수 없어요.",
            confirmLabel = "삭제",
            destructive = true,
        )
    }
}
