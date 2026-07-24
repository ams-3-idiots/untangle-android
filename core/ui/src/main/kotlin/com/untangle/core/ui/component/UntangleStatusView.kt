package com.untangle.core.ui.component

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.untangle.core.designsystem.component.TangleFace
import com.untangle.core.designsystem.component.UntangleIconCircle
import com.untangle.core.designsystem.theme.UntangleTheme

/** Hero illustration footprints — no dimens slot covers a full-screen state illustration. */
private val MascotSize = 96.dp
private val IconCircleSize = 72.dp

/**
 * Shared centred status layout — [illustration] slot, `title2` [title], `body3`
 * [description], optional [below] slot. The single source behind [UntangleEmptyState]
 * and [UntangleErrorState], so the two full-content states share one rhythm.
 *
 * `internal`, not `private`: shared across the state files in this package but not part
 * of `core:ui`'s public surface. Sizing / centring is the caller's [modifier]; only
 * horizontal `gutter` padding is applied here.
 */
@Composable
internal fun StatusColumn(
    title: String,
    description: String,
    modifier: Modifier = Modifier,
    below: (@Composable () -> Unit)? = null,
    illustration: @Composable () -> Unit,
) {
    val colors = UntangleTheme.colors
    val typography = UntangleTheme.typography
    val dimens = UntangleTheme.dimens
    Column(
        modifier = modifier.padding(horizontal = dimens.gutter),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        illustration()
        Spacer(Modifier.height(dimens.space5))
        Text(
            text = title,
            style = typography.title2,
            color = colors.label.strong,
            textAlign = TextAlign.Center,
        )
        Spacer(Modifier.height(dimens.space2))
        Text(
            text = description,
            style = typography.body3,
            color = colors.label.neutral,
            textAlign = TextAlign.Center,
        )
        if (below != null) {
            Spacer(Modifier.height(dimens.space5))
            below()
        }
    }
}

/**
 * The 탱글 마스코트 illustration used by [UntangleEmptyState] — a [TangleFace] clipped
 * to a circle. A resting [eyesUp] look is the default; empty screens stay non-negative.
 */
@Composable
internal fun StatusMascot(eyesUp: Boolean = true) {
    TangleFace(
        eyesUp = eyesUp,
        modifier = Modifier.clip(CircleShape),
        size = MascotSize,
    )
}

/**
 * The tinted icon-circle illustration used by [UntangleErrorState] (and by
 * [UntangleEmptyState] when the mascot is opted out).
 */
@Composable
internal fun StatusIconCircle(
    icon: ImageVector,
    iconTint: Color,
    iconBackground: Color,
) {
    UntangleIconCircle(
        backgroundColor = iconBackground,
        contentColor = iconTint,
        size = IconCircleSize,
    ) {
        Icon(imageVector = icon, contentDescription = null)
    }
}
