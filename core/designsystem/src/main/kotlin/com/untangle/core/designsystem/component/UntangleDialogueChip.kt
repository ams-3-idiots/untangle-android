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
 * Figma Etc/Dialogue `183:12669` — 이름과 달리 title/buttons가 없는 토스트 필이다
 * (확인 서피스는 [UntangleDialog]). 원본의 4dp backdrop blur는 plain Compose 대응물이
 * 없어 이식하지 않았다.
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
            .background(UntangleTheme.colors.background.dim.copy(alpha = 0.5f))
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
