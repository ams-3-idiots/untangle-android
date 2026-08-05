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
 * **디자인 정본 부재** — Figma에 title/body/buttons 다이얼로그 컴포넌트가 없어(Etc/Dialogue는
 * 토스트 필 → [UntangleDialogueChip]) 앱이 임의 설계한 서피스다.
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

/** [Dialog] 윈도우 없는 서피스 — 프리뷰가 렌더할 수 있도록 분리했다. */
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
                // Solid/Primary 스펙이 `primary.normal`을 배경으로 읽으므로 이 서브트리에서만
                // 그 슬롯을 danger로 갈아끼운다. spec이 다른 슬롯을 읽게 바뀌면 함께 갱신할 것.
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
