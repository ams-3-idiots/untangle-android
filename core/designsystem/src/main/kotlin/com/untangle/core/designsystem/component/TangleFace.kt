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

/** Etc/Tangle is authored on a 68×68 grid — every drawn value scales from this edge. */
private const val TANGLE_BASE = 68f

/**
 * 탱글 — Untangle's mascot face (Figma "[Design] UX-UI" **Etc/Tangle** component set
 * `112:572`: Eye=Up `112:571` / Eye=Down `112:573`). A soft radial violet glow with two
 * rounded-rectangle eyes, drawn **programmatically** (the source is plain
 * gradient + simple geometry — no asset needed, so it stays crisp at any size and
 * recolours with the theme). Intended for the FAB face and empty states; actual
 * wiring is #99's concern.
 *
 * The face fills a square; clip at the call site when a circle is needed (see the
 * FAB preview below). Gradient stops resolve to `primary` ramp tokens — no raw hex:
 * stop0 `#B9A6FE`=Violet300=`primary.light`, stop0.375/1.0 `#D5C9FF`=Violet200 has no
 * ramp slot so the **nearest** slot `primary.lighter`(Violet100, ΔRGB(21,27,0) vs
 * Violet300 ΔRGB(28,35,1)) is used, stop0.84 `#F4F2FF`=Violet50=`background.lightViolet`,
 * eyes `#6A45E7`=Violet600=`primary.dark` (all exact except the Violet200 stops).
 *
 * @param eyesUp eye variant — `true` = Eye=Up (eyes upper-left, the default resting
 *   look), `false` = Eye=Down (eyes lower-right, e.g. "looking at your list").
 * @param size square edge; defaults to the authored 68dp (FAB-friendly — `dimens.fabSize`
 *   is 64dp, pass it explicitly for that case).
 */
@Composable
fun TangleFace(
    eyesUp: Boolean,
    modifier: Modifier = Modifier,
    size: Dp = 68.dp,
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
        // Figma radial gradient: userSpace center translate(5, -9.5), uniform scale 100.262
        // (the rotate(56.39°) is a no-op on a circular gradient).
        drawRect(
            brush = Brush.radialGradient(
                colorStops = glowStops,
                center = Offset(5f * scale, -9.5f * scale),
                radius = 100.262f * scale,
            ),
        )
        // Eyes: 8×13 rounded rects (rx 4). Up variant at (15,20)+(30,20), Down at (30,35)+(45,35).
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

/** FAB 조합 예시 (#99 배선 참고): 원형 클립 + fabSize + press-shrink — 마스코트가 곧 버튼 면. */
@Preview(showBackground = true)
@Composable
private fun TangleFaceFabPreview() {
    UntangleTheme {
        val fabSize = UntangleTheme.dimens.fabSize
        Box(
            modifier = Modifier
                .padding(16.dp)
                .size(fabSize)
                .clip(CircleShape)
                .pressScale(pressedScale = UntangleDimens.PRESS_SCALE_CONTROL, onClick = {}),
        ) {
            TangleFace(eyesUp = true, size = fabSize)
        }
    }
}
