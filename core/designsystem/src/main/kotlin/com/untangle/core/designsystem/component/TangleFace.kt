package com.untangle.core.designsystem.component

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.untangle.core.designsystem.theme.UntangleDimens
import com.untangle.core.designsystem.theme.UntangleTheme

/** Etc/Tangle 원본 68×68 그리드 — 아래 드로잉 좌표가 전부 이 변 기준으로 스케일된다. */
private const val TANGLE_BASE = 68f
private val TangleFaceDefaultSize = 68.dp

/**
 * Figma Etc/Tangle `112:572`(Eye=Up `112:571` / Eye=Down `112:573`).
 * 얼굴은 정사각을 채운다 — **원이 필요하면 호출부에서 클립**한다(아래 FAB 프리뷰).
 */
@Composable
fun TangleFace(
    eyesUp: Boolean,
    modifier: Modifier = Modifier,
    size: Dp = TangleFaceDefaultSize,
) {
    val colors = UntangleTheme.colors
    val glowStops = arrayOf(
        0f to colors.primary.light,
        0.375f to colors.primary.lighter,
        0.841346f to colors.background.lightViolet,
        1f to colors.primary.lighter,
    )
    val eyeColor = colors.primary.dark
    Canvas(modifier = modifier.size(size)) {
        val scale = this.size.minDimension / TANGLE_BASE
        // 원본의 rotate(56.39°)는 원형 그라디언트라 no-op — center/radius만 이식했다.
        drawRect(
            brush = Brush.radialGradient(
                colorStops = glowStops,
                center = Offset(5f * scale, -9.5f * scale),
                radius = 100.262f * scale,
            ),
        )
        val eyeSize = Size(8f * scale, 13f * scale)
        val eyeCorner = CornerRadius(4f * scale)
        val eyeOrigins = if (eyesUp) {
            listOf(Offset(15f, 20f), Offset(30f, 20f))
        } else {
            listOf(Offset(30f, 35f), Offset(45f, 35f))
        }
        eyeOrigins.forEach { origin ->
            drawRoundRect(
                color = eyeColor,
                topLeft = origin * scale,
                size = eyeSize,
                cornerRadius = eyeCorner,
            )
        }
    }
}

@Preview(showBackground = true)
@Composable
private fun TangleFacePreview() {
    UntangleTheme {
        Row(
            modifier = Modifier.padding(16.dp),
            horizontalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            TangleFace(eyesUp = true)
            TangleFace(eyesUp = false)
        }
    }
}

@Preview(showBackground = true)
@Composable
private fun TangleFaceFabPreview() {
    UntangleTheme {
        val previewSize = UntangleTheme.dimens.space16
        Box(
            modifier = Modifier
                .padding(16.dp)
                .size(previewSize)
                .clip(CircleShape)
                .pressScaleClickable(onClick = {}, pressedScale = UntangleDimens.PRESS_SCALE_CONTROL),
        ) {
            TangleFace(eyesUp = true, size = previewSize)
        }
    }
}
