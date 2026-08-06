package com.untangle.core.designsystem.component

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.MutableTransitionState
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
import com.untangle.core.designsystem.R
import com.untangle.core.designsystem.theme.LocalUntangleColors
import com.untangle.core.designsystem.theme.UntangleTheme

/**
 * Confirm dialog — **디자인 정본 부재**: the "[Design] UX-UI" Figma has no
 * title/body/buttons dialog component (Etc/Dialogue is a toast pill →
 * [UntangleDialogueChip]), so this surface is an app-designed stopgap; **디자이너
 * 다이얼로그 디자인 도착 시 재정합**(`docs/design/designer-token-mapping-confirmation.md`).
 *
 * A plain [Dialog] wrapper: white surface on `shapes.card`, `title3` heading, optional
 * `body3` body, and a right-aligned [UntangleButton] row — dismiss = Text/Assistive,
 * confirm = Solid/Primary.
 *
 * @param onConfirm fired by the confirm button (caller closes the dialog itself).
 * @param onDismissRequest fired by the dismiss button, back press and outside touch.
 * @param dismissLabel dismiss button label; `null` drops the button (confirm-only notice).
 * @param destructive renders the confirm action in the danger tone (`priorityHigh.strong`).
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
) {
    Dialog(onDismissRequest = onDismissRequest) {
        // 등장만 애니메이션한다. 퇴장은 호출부가 `if (flag)`로 이 컴포저블을 즉시 걷어내면서
        // Dialog 윈도우째 사라져 어떤 exit도 그려질 틈이 없다 — 퇴장까지 주려면 호출부가
        // 애니메이션 완료를 기다렸다 플래그를 내려야 해서 아톰 시그니처가 바뀐다.
        val visible = remember { MutableTransitionState(false) }.apply { targetState = true }
        val motion = UntangleTheme.motion
        AnimatedVisibility(
            visibleState = visible,
            enter = fadeIn(motion.spec(motion.durationFast)) +
                scaleIn(motion.spec(motion.durationFast), initialScale = DIALOG_ENTER_SCALE),
            exit = ExitTransition.None,
        ) {
            UntangleDialogContent(
                title = title,
                onConfirm = onConfirm,
                onDismissRequest = onDismissRequest,
                modifier = modifier,
                text = text,
                confirmLabel = confirmLabel,
                dismissLabel = dismissLabel,
                destructive = destructive,
            )
        }
    }
}

/** 등장 시작 배율 — 더 작게 잡으면 확인 다이얼로그가 튀어나오는 인상이 된다. */
private const val DIALOG_ENTER_SCALE = 0.92f

/** Dialog surface without the [Dialog] window (split out so previews can render it). */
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
                // destructive: Solid/Primary 스펙이 `primary.normal` 배경이므로 이 서브트리에서만
                // normal을 priorityHigh.strong으로 재지정해 danger fill을 얻는다(아톰 시그니처
                // 불변). spec이 다른 슬롯으로 옮겨가면 함께 갱신할 것.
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
