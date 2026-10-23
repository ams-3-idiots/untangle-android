package com.untangle.feature.chat.presentation.util

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.BlurEffect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.graphics.layer.CompositingStrategy as LayerCompositingStrategy

/**
 * 대화가 위·아래 끝에서 흐려지며 사라진다 — 끝 띠([topBand]·[bottomBand])에서 선명한 원본은 끝으로 갈수록 투명해지고
 * 그 자리를 흐린 사본이 잠깐 채웠다가 함께 사라진다. 그 끝 너머에 가려진 내용이 있을 때만 켜서, 끝까지 내린
 * 대화의 마지막 메시지는 흐려지지 않는다. RenderEffect가 없는 API 30 이하에서는 흐림 없이 투명해지기만 한다.
 */
@Composable
internal fun Modifier.blurredEdges(top: Boolean, bottom: Boolean, topBand: Dp, bottomBand: Dp): Modifier {
    val topStrength by animateFloatAsState(if (top) 1f else 0f, label = "topEdge")
    val bottomStrength by animateFloatAsState(if (bottom) 1f else 0f, label = "bottomEdge")
    return graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
        .drawWithCache {
            // `record(size)` 안의 `size`는 띠 크기라 전체 높이를 밖에서 잡는다 — 안에서 읽으면 아래 띠에 맨 위 내용이 비친다.
            val height = size.height
            val topPx = topBand.toPx().coerceAtMost(height / 2)
            val bottomPx = bottomBand.toPx().coerceAtMost(height / 2)
            val blur = EDGE_BLUR.toPx()
            val content = obtainGraphicsLayer()
            val topLayer = obtainGraphicsLayer()
            val bottomLayer = obtainGraphicsLayer()
            listOf(topLayer, bottomLayer).forEach {
                it.renderEffect = BlurEffect(blur, blur, TileMode.Decal)
                it.compositingStrategy = LayerCompositingStrategy.Offscreen
            }
            val bandMask = Brush.verticalGradient(
                0f to Color.Transparent,
                0.5f to Color.Black.copy(alpha = EDGE_BLUR_PEAK),
                1f to Color.Transparent,
            )
            onDrawWithContent {
                content.record { this@onDrawWithContent.drawContent() }
                drawLayer(content)
                drawRect(
                    Brush.verticalGradient(
                        0f to Color.Black.copy(alpha = 1f - topStrength),
                        topPx / height to Color.Black,
                        1f - bottomPx / height to Color.Black,
                        1f to Color.Black.copy(alpha = 1f - bottomStrength),
                    ),
                    blendMode = BlendMode.DstIn,
                )
                topLayer.alpha = topStrength
                topLayer.record(IntSize(size.width.toInt(), topPx.toInt())) {
                    drawLayer(content)
                    drawRect(bandMask, blendMode = BlendMode.DstIn)
                }
                drawLayer(topLayer)
                bottomLayer.alpha = bottomStrength
                bottomLayer.record(IntSize(size.width.toInt(), bottomPx.toInt())) {
                    translate(top = bottomPx - height) { drawLayer(content) }
                    drawRect(bandMask, blendMode = BlendMode.DstIn)
                }
                translate(top = height - bottomPx) { drawLayer(bottomLayer) }
            }
        }
}

private val EDGE_BLUR = 8.dp
private const val EDGE_BLUR_PEAK = 0.6f
