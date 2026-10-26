package com.untangle.feature.chat.presentation.component

import android.provider.Settings
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterExitState
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.StartOffset
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.keyframes
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.isImeVisible
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Matrix
import androidx.compose.ui.graphics.Paint
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.untangle.core.designsystem.component.TangleEye
import com.untangle.core.designsystem.component.TangleFace
import com.untangle.core.designsystem.theme.UntangleTheme
import kotlinx.coroutines.delay

// Figma Chat/Mascot `2524:61664`는 받침 80 기준이다. 탭 헤더에서는 52로 줄이고 구름 좌표도 같은 비율로 줄인다.
private const val FIGMA_BASE = 80f
private const val OPEN_MILLIS = 200
private const val OPEN_START_SCALE = 0.85f
private const val ANSWER_LOOK_MILLIS = 2500L

/**
 * 탱글이의 눈은 화면에서 일어나는 일을 바라본다 — AI 생각 중은 구름(오른쪽 위), 답이 막 오면 2.5초 동안 AI 말풍선(왼쪽 아래),
 * 키보드나 녹음 바가 떠 있으면 입력 쪽(오른쪽 아래), 그 밖에는 위다.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun ChatMascot(
    loading: Boolean,
    listening: Boolean,
    modifier: Modifier = Modifier,
) {
    val colors = UntangleTheme.colors
    val baseSize = UntangleTheme.dimens.space13
    var answering by remember { mutableStateOf(false) }
    var wasLoading by remember { mutableStateOf(loading) }
    LaunchedEffect(loading) {
        val answered = wasLoading && !loading
        wasLoading = loading
        if (answered) {
            answering = true
            delay(ANSWER_LOOK_MILLIS)
            answering = false
        }
    }
    val eye = when {
        loading -> TangleEye.UpRight
        answering -> TangleEye.DownLeft
        WindowInsets.isImeVisible || listening -> TangleEye.DownRight
        else -> TangleEye.Up
    }
    // 동작 줄이기(애니메이션 배율 0)면 깜빡이지 않는다.
    val context = LocalContext.current
    val reduceMotion = remember {
        Settings.Global.getFloat(context.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) == 0f
    }
    val appear = remember { Animatable(0f) }
    LaunchedEffect(Unit) { appear.animateTo(1f, tween(OPEN_MILLIS)) }

    Box(modifier = modifier) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .graphicsLayer {
                    val scale = OPEN_START_SCALE + (1f - OPEN_START_SCALE) * appear.value
                    scaleX = scale
                    scaleY = scale
                    alpha = appear.value
                }
                .size(baseSize)
                .shadow(UntangleTheme.dimens.popElevation, CircleShape, ambientColor = colors.label.strong, spotColor = colors.label.strong)
                .background(colors.background.basic, CircleShape),
        ) {
            TangleFace(
                eye = eye,
                blinking = !reduceMotion,
                modifier = Modifier.clip(CircleShape),
                size = UntangleTheme.dimens.space10,
            )
        }
        ThinkingCloud(
            visible = loading,
            baseSize = baseSize,
            modifier = Modifier.offset(x = baseSize * (CLOUD_X / FIGMA_BASE)),
        )
    }
}

// Etc/Thinking Cloud `2524:62215` — 72×32 프레임 좌표. 받침 왼쪽 위에서 (79, 0)에 둔다.
private const val CLOUD_X = 79f
private const val CLOUD_WIDTH = 72f
private const val CLOUD_HEIGHT = 32f
private val SmallPuffCenter = Offset(5f, 27f)
private const val SMALL_PUFF_RADIUS = 3.5f
private val MiddlePuffCenter = Offset(15.5f, 19f)
private const val MIDDLE_PUFF_RADIUS = 5f
private val BodyCenter = Offset(47.25f, 14.75f)
private val DotCenters = listOf(Offset(38f, 20f), Offset(47f, 20f), Offset(56f, 20f))
private const val DOT_RADIUS = 2.3f
private const val DOT_DIM_ALPHA = 0.3f
private const val SHADOW_RADIUS = 12f
private const val SHADOW_DY = 8f
private const val SHADOW_ALPHA = 0.12f
private const val POP_MILLIS = 160
private const val POP_STAGGER_MILLIS = 80
private const val EXIT_MILLIS = 150
private const val DOT_CYCLE_MILLIS = 1200
private const val DOT_STAGGER_MILLIS = 300

// 애셋의 구름 몸통 경로(SVG 117×77.5)다. 72×32 프레임은 그 SVG의 (22.5, 15)에서 시작한다.
private const val CLOUD_BODY_PATH =
    "M70.5 16C75.8091 16 80.2386 19.7615 81.2715 24.7646C81.9864 24.5928 82.7324 24.5 83.5 24.5" +
        "C88.7467 24.5 93 28.7533 93 34C93 39.2467 88.7467 43.5 83.5 43.5C82.4358 43.5 81.4133 43.3228 80.458 43" +
        "H57.5C57.3494 43 57.2 42.9937 57.0518 42.9844C56.8691 42.9943 56.6851 43 56.5 43" +
        "C50.9772 43 46.5 38.5228 46.5 33C46.5 27.4772 50.9772 23 56.5 23C57.7403 23 58.9275 23.2269 60.0234 23.6396" +
        "C61.4437 19.2081 65.5969 16 70.5 16Z"
private val CloudSvgOrigin = Offset(22.5f, 15f)

/** 작은 원 → 중간 원 → 구름 순서로 0.08초 간격 팝하고, 사라질 때는 함께 0.15초 줄며 흐려진다. 점은 0.3초마다 차례로 진해진다. */
@Composable
private fun ThinkingCloud(visible: Boolean, baseSize: Dp, modifier: Modifier = Modifier) {
    AnimatedVisibility(
        visible = visible,
        modifier = modifier,
        enter = EnterTransition.None,
        exit = fadeOut(tween(EXIT_MILLIS)),
    ) {
        val colors = UntangleTheme.colors
        val puffScales = List(3) { order ->
            transition.animateFloat(
                transitionSpec = {
                    if (targetState == EnterExitState.Visible) {
                        tween(POP_MILLIS, delayMillis = order * POP_STAGGER_MILLIS)
                    } else {
                        tween(EXIT_MILLIS)
                    }
                },
                label = "cloudPuff",
            ) { if (it == EnterExitState.Visible) 1f else 0f }
        }
        val dots = rememberInfiniteTransition(label = "cloudDots")
        val dotAlphas = DotCenters.indices.map { index ->
            dots.animateFloat(
                initialValue = DOT_DIM_ALPHA,
                targetValue = DOT_DIM_ALPHA,
                animationSpec = infiniteRepeatable(
                    keyframes {
                        durationMillis = DOT_CYCLE_MILLIS
                        1f at DOT_STAGGER_MILLIS / 2
                        DOT_DIM_ALPHA at DOT_STAGGER_MILLIS
                    },
                    initialStartOffset = StartOffset(DOT_CYCLE_MILLIS - index * DOT_STAGGER_MILLIS),
                ),
                label = "cloudDot",
            )
        }
        val cloudColor = colors.background.basic
        val shadowColor = colors.label.strong.copy(alpha = SHADOW_ALPHA).toArgb()
        val dotColor = colors.primary.normal
        Spacer(
            modifier = Modifier
                .size(baseSize * (CLOUD_WIDTH / FIGMA_BASE), baseSize * (CLOUD_HEIGHT / FIGMA_BASE))
                .drawWithCache {
                    val unit = size.width / CLOUD_WIDTH
                    val body = PathParser().parsePathString(CLOUD_BODY_PATH).toPath().apply {
                        translate(-CloudSvgOrigin)
                        transform(Matrix().apply { scale(unit, unit) })
                    }
                    // 그림자는 원·몸통 셋을 하나로 묶어 내리는 애셋의 drop shadow다 — 겹치지 않는 셋에 각각 걸어도 같다.
                    val paint = Paint().apply {
                        color = cloudColor
                        asFrameworkPaint().setShadowLayer(SHADOW_RADIUS * unit, 0f, SHADOW_DY * unit, shadowColor)
                    }
                    onDrawBehind {
                        scale(puffScales[0].value, SmallPuffCenter * unit) {
                            drawIntoCanvas { it.drawCircle(SmallPuffCenter * unit, SMALL_PUFF_RADIUS * unit, paint) }
                        }
                        scale(puffScales[1].value, MiddlePuffCenter * unit) {
                            drawIntoCanvas { it.drawCircle(MiddlePuffCenter * unit, MIDDLE_PUFF_RADIUS * unit, paint) }
                        }
                        scale(puffScales[2].value, BodyCenter * unit) {
                            drawIntoCanvas { it.drawPath(body, paint) }
                            DotCenters.forEachIndexed { index, center ->
                                drawCircle(dotColor, DOT_RADIUS * unit, center * unit, alpha = dotAlphas[index].value)
                            }
                        }
                    }
                },
        )
    }
}

@Preview(showBackground = true, widthDp = 200, heightDp = 120)
@Composable
private fun ChatMascotThinkingPreview() {
    UntangleTheme {
        ChatMascot(loading = true, listening = false, modifier = Modifier.offset(24.dp, 24.dp))
    }
}
