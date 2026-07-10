package com.untangle.core.designsystem.component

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
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.window.Dialog
import com.untangle.core.designsystem.theme.LocalUntangleColors
import com.untangle.core.designsystem.theme.UntangleTheme

/**
 * Confirm dialog — **디자인 정본 부재, 사용자 승인 설계(#97)**: the "[Design] UX-UI" Figma
 * has no title/body/buttons dialog component (Etc/Dialogue is a toast pill →
 * [UntangleDialogueChip]), so this surface is an app-designed stopgap assembled from
 * system tokens; **디자이너 다이얼로그 디자인 도착 시 재정합** (질문 등재:
 * `docs/design/designer-token-mapping-confirmation.md` #97 절).
 *
 * A plain [Dialog] wrapper (bare MaterialTheme → 서피스 색 명시 전달): white
 * `background.basic` surface on `shapes.card`, `title3` heading, optional `body3` body
 * in `label.neutral`, and a right-aligned [UntangleButton] row — dismiss = Text/Assistive
 * (hidden when [dismissLabel] is null), confirm = Solid/Primary. [destructive] swaps the
 * confirm fill to `priorityHigh.strong` (glyph stays `staticWhite`) by locally re-pointing
 * `primary.normal` for that one button — the atom keeps its signature (compose-component
 * §5: no per-call colour seam without user sign-off).
 *
 * @param title one-line heading stating the decision.
 * @param onConfirm fired by the confirm button (caller closes the dialog itself).
 * @param onDismissRequest fired by the dismiss button, back press and outside touch.
 * @param text optional supporting body under the title.
 * @param confirmLabel confirm button label (기본 "확인").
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
    confirmLabel: String = "확인",
    dismissLabel: String? = "취소",
    destructive: Boolean = false,
) {
    Dialog(onDismissRequest = onDismissRequest) {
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

/** Dialog surface without the [Dialog] window (split out so previews can render it). */
@Composable
private fun UntangleDialogContent(
    title: String,
    onConfirm: () -> Unit,
    onDismissRequest: () -> Unit,
    modifier: Modifier = Modifier,
    text: String? = null,
    confirmLabel: String = "확인",
    dismissLabel: String? = "취소",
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
                // destructive 시임: Solid/Primary는 `primary.normal` 배경 + `staticWhite` 글리프
                // 스펙이므로(UntangleButton.spec), 이 서브트리에서만 normal을 priorityHigh.strong으로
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
