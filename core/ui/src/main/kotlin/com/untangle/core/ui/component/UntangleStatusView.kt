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
 * Shared centred status layout — an [illustration] slot on top (the 탱글 마스코트 for empty
 * states, a tinted [StatusIconCircle] for errors), a `title2` [title], a `body3`
 * [description], and an optional [below] slot (retry button / extra action) separated from
 * the copy by a `space5` gap. This is the single source of the illustration + title +
 * description column behind [UntangleEmptyState] and [UntangleErrorState], so the two
 * full-content states render with the same rhythm regardless of which illustration they show.
 *
 * `internal`, not `private`: it is shared across the two state files in this package but is
 * not part of `core:ui`'s public surface. Sizing / centring is delegated to the caller's
 * [modifier]; only horizontal `gutter` padding is applied here.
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
 * The 탱글 마스코트 illustration used by [UntangleEmptyState] — a friendly [TangleFace]
 * clipped to a circle so it reads as a soft, contained hero blob (Figma **Etc/Tangle**).
 * A resting [eyesUp] look is the default; empty screens stay non-negative [#77].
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
 * [UntangleEmptyState] when the mascot is opted out) — a soft [UntangleIconCircle] disc
 * with a coloured glyph, matching the "soft spot" icon-tile language.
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
