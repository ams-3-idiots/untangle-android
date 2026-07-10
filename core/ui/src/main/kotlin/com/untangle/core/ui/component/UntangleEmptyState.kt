package com.untangle.core.ui.component

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.WavingHand
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.tooling.preview.Preview
import com.untangle.core.designsystem.theme.UntangleTheme

/**
 * Full-content empty state — a friendly [icon] in a soft circle above a [title] and
 * [description], with an optional [action] (e.g. a CTA button) below. Generalises the
 * feature-private "아직 할 일이 없어요" placeholder so 2+ features share one neutral,
 * non-negative empty screen [#77]. Domain-free: the copy and glyph are hoisted, so it
 * knows nothing about todos or chat.
 *
 * @param icon the illustrative glyph shown inside the [iconBackground] circle.
 * @param title the primary line (`title2` / `ink`).
 * @param description the supporting line (`body3` / `label.neutral`).
 * @param iconTint the glyph colour; defaults to `lavender`.
 * @param iconBackground the circle tint; defaults to `primary.lighter`.
 * @param action optional content rendered below the copy with a `space5` gap above it.
 */
@Composable
fun UntangleEmptyState(
    icon: ImageVector,
    title: String,
    description: String,
    modifier: Modifier = Modifier,
    iconTint: Color = UntangleTheme.colors.primary.normal,
    iconBackground: Color = UntangleTheme.colors.primary.lighter,
    action: (@Composable () -> Unit)? = null,
) {
    StatusColumn(
        icon = icon,
        title = title,
        description = description,
        iconTint = iconTint,
        iconBackground = iconBackground,
        modifier = modifier,
        below = action,
    )
}

@Preview(showBackground = true)
@Composable
private fun UntangleEmptyStatePreview() {
    UntangleTheme {
        UntangleEmptyState(
            icon = Icons.Filled.WavingHand,
            title = "아직 할 일이 없어요",
            description = "머릿속에 떠오르는 걸 편하게 쏟아내 보세요",
            modifier = Modifier.fillMaxSize(),
        )
    }
}
