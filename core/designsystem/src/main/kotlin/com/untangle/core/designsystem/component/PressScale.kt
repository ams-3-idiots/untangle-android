package com.untangle.core.designsystem.component

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.scale
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.Role

/**
 * "Press-shrink" feedback (DESIGN-SPEC §1 motion): the element scales down while
 * pressed and springs back on release. Also wires optional tap / long-press handlers
 * so a single modifier covers both the visual and the gesture.
 *
 * Use `PRESS_SCALE_CONTROL` (0.95) for chips/buttons/fab and `PRESS_SCALE_CARD` (0.98)
 * for cards (see [com.untangle.core.designsystem.theme.UntangleDimens]).
 *
 * @param pressedScale target scale while held.
 * @param enabled when false, no scaling and gestures are ignored.
 * @param onClick invoked on tap (optional — pass null for display-only shrink).
 * @param onLongClick invoked on long-press (e.g. todo-row options sheet).
 */
fun Modifier.pressScale(
    pressedScale: Float = 0.95f,
    enabled: Boolean = true,
    onClick: (() -> Unit)? = null,
    onLongClick: (() -> Unit)? = null,
): Modifier = composed {
    if (!enabled) return@composed this

    var pressed by remember { mutableStateOf(false) }
    val scale by animateFloatAsState(
        targetValue = if (pressed) pressedScale else 1f,
        label = "pressScale",
    )
    this
        .scale(scale)
        .pointerInput(onClick, onLongClick) {
            detectTapGestures(
                onPress = {
                    pressed = true
                    tryAwaitRelease()
                    pressed = false
                },
                onTap = onClick?.let { { _ -> it() } },
                onLongPress = onLongClick?.let { { _ -> it() } },
            )
        }
}

/**
 * Accessible, ripple-free clickable with press-shrink feedback — the standard gesture
 * for controls (chips, pill buttons, fab). Unlike [pressScale] this exposes proper
 * click semantics (a11y [role]) via `Modifier.clickable`, and suppresses the default
 * Material ripple in favour of the warm design's scale feedback.
 */
@Composable
fun Modifier.pressScaleClickable(
    onClick: () -> Unit,
    pressedScale: Float = 0.95f,
    enabled: Boolean = true,
    role: Role = Role.Button,
): Modifier {
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (pressed && enabled) pressedScale else 1f,
        label = "pressScaleClickable",
    )
    return this
        .scale(scale)
        .clickable(
            interactionSource = interaction,
            indication = null,
            enabled = enabled,
            role = role,
            onClick = onClick,
        )
}
