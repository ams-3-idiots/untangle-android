package com.untangle.core.designsystem.component

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.shrinkVertically
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier

@Composable
fun UntangleExpandVisibility(
    visible: Boolean,
    modifier: Modifier = Modifier,
    animateCollapse: Boolean = true,
    content: @Composable () -> Unit,
) {
    AnimatedVisibility(
        visible = visible,
        enter = expandVertically(animationSpec = tween(durationMillis = 200, easing = FastOutSlowInEasing)),
        exit = if (animateCollapse) {
            shrinkVertically(animationSpec = tween(durationMillis = 180, easing = FastOutSlowInEasing))
        } else {
            ExitTransition.None
        },
        modifier = modifier,
    ) {
        content()
    }
}
