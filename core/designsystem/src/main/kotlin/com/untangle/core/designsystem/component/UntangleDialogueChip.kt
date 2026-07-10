package com.untangle.core.designsystem.component

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.untangle.core.designsystem.theme.UntangleTheme

/**
 * Transient message pill (Figma [Component] Etc — Etc/Dialogue `183:12669`, #97): a dim
 * translucent capsule with a single line of `body4` text in `staticWhite` — the design
 * system's toast-style feedback surface (e.g. "할 일 저장이 완료되었어요"). Named after the
 * Figma node; renamed from `UntangleDialog` (#97 통합) so that name could go to the
 * confirm dialog ([UntangleDialog]).
 *
 * NOTE(#97): despite the "Dialogue" name this Figma component has **no title/buttons** —
 * it is not an M3 AlertDialog-style confirm surface (that need is covered by
 * [UntangleDialog], an app-designed stopgap). The design's 15dp radius equals half the
 * 29dp pill height → `shapes.pill`; its 4dp backdrop blur has no plain-Compose
 * equivalent (platform deviation, reported). Placement and timing belong to the
 * caller — this atom is only the surface.
 */
@Composable
fun UntangleDialogueChip(
    text: String,
    modifier: Modifier = Modifier,
) {
    Text(
        text = text,
        color = UntangleTheme.colors.staticWhite,
        style = UntangleTheme.typography.body4,
        modifier = modifier
            .clip(UntangleTheme.shapes.pill)
            // Background/Dim(Gray900) @ 50% — Etc/Dialogue 전용 오버레이 톤. 시맨틱 슬롯
            // 승격 후보(#97 보고): scrim(30%)과 다른 알파라 토큰 합성으로 파생.
            .background(UntangleTheme.colors.background.dim.copy(alpha = 0.5f)) // rgba(26,26,36,0.50)
            .padding(
                horizontal = UntangleTheme.dimens.space5,
                vertical = UntangleTheme.dimens.space1,
            ),
    )
}

@Preview(showBackground = true, backgroundColor = 0xFFF9F9FB)
@Composable
private fun UntangleDialogueChipPreview() {
    UntangleTheme {
        UntangleDialogueChip(
            text = "할 일 저장이 완료되었어요",
            modifier = Modifier.padding(8.dp),
        )
    }
}
