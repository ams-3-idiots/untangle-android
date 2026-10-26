package com.untangle.core.designsystem.component

import androidx.compose.animation.core.EaseIn
import androidx.compose.animation.core.EaseOut
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateOffsetAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.keyframes
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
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
private const val EYE_WIDTH = 8f
private const val EYE_HEIGHT = 13f
private const val EYE_CLOSED_HEIGHT = 2f
private const val EYE_CORNER = 4f
private const val EYE_CLOSED_CORNER = 1f
private const val EYE_GAP = 15f
private const val EYE_MOVE_MILLIS = 180
private const val BLINK_CYCLE_MILLIS = 2500
private const val BLINK_CLOSE_AT = 2250
private const val BLINK_CLOSED_AT = 2330
private const val BLINK_OPEN_AT = 2380

/** Etc/Tangle Blink `2524:62134`의 눈 방향 — 값은 68 그리드에서 왼쪽 눈의 왼쪽 위 좌표다. */
enum class TangleEye(internal val origin: Offset) {
    Up(Offset(15f, 20f)),
    UpRight(Offset(30f, 20f)),
    DownLeft(Offset(15f, 35f)),
    DownRight(Offset(30f, 35f)),
}

/**
 * Figma Etc/Tangle `112:572` · Etc/Tangle Blink `2524:62134`.
 * 얼굴은 정사각을 채운다 — **원이 필요하면 호출부에서 클립**한다(아래 FAB 프리뷰).
 * 눈은 방향이 바뀌면 0.18초 동안 옮겨 가고, [blinking]이면 2.5초마다 세로로 납작해지며 감긴다.
 */
@Composable
fun TangleFace(
    modifier: Modifier = Modifier,
    eye: TangleEye = TangleEye.Up,
    blinking: Boolean = false,
    size: Dp = TangleFaceDefaultSize,
) {
    val colors = UntangleTheme.colors
    val glowStops = arrayOf(
        0f to colors.primary.light,
        0.375f to colors.tangleGlow,
        0.841346f to colors.background.lightViolet,
        1f to colors.tangleGlow,
    )
    val eyeColor = colors.primary.dark
    val eyeOrigin = animateOffsetAsState(eye.origin, tween(EYE_MOVE_MILLIS), label = "tangleEye")
    val openness: State<Float> = if (blinking) {
        rememberInfiniteTransition(label = "tangleBlink").animateFloat(
            initialValue = 1f,
            targetValue = 1f,
            animationSpec = infiniteRepeatable(
                keyframes {
                    durationMillis = BLINK_CYCLE_MILLIS
                    1f at BLINK_CLOSE_AT using EaseIn
                    0f at BLINK_CLOSED_AT
                    0f at BLINK_OPEN_AT using EaseOut
                },
            ),
            label = "tangleBlink",
        )
    } else {
        remember { mutableFloatStateOf(1f) }
    }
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
        val open = openness.value
        val eyeHeight = EYE_CLOSED_HEIGHT + (EYE_HEIGHT - EYE_CLOSED_HEIGHT) * open
        val eyeCorner = CornerRadius((EYE_CLOSED_CORNER + (EYE_CORNER - EYE_CLOSED_CORNER) * open) * scale)
        // 감길 때 눈의 세로 가운데를 지킨다.
        val left = eyeOrigin.value + Offset(0f, (EYE_HEIGHT - eyeHeight) / 2)
        listOf(left, left + Offset(EYE_GAP, 0f)).forEach { origin ->
            drawRoundRect(
                color = eyeColor,
                topLeft = origin * scale,
                size = Size(EYE_WIDTH * scale, eyeHeight * scale),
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
            TangleEye.entries.forEach { TangleFace(eye = it) }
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
            TangleFace(size = previewSize)
        }
    }
}
