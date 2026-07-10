package com.untangle.core.ui.component

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Inbox
import androidx.compose.material.icons.filled.WavingHand
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.tooling.preview.Preview
import com.untangle.core.designsystem.theme.UntangleTheme

/**
 * Full-content empty state — a friendly illustration above a [title] and [description],
 * with an optional [action] (e.g. a CTA button) below. Generalises the feature-private
 * "아직 할 일이 없어요" placeholder so 2+ features share one neutral, non-negative empty
 * screen [#77]. Domain-free: the copy and glyph are hoisted, so it knows nothing about
 * todos or chat.
 *
 * By default the illustration is the **탱글 마스코트** ([StatusMascot] / Figma Etc/Tangle,
 * #98) — the friendliest fit for an empty screen. Set [useMascot] `= false` to fall back to
 * the tinted [icon] circle instead (using [icon] / [iconTint] / [iconBackground]); those
 * three params drive that fallback path.
 *
 * @param icon the glyph shown inside the [iconBackground] circle when [useMascot] is false.
 * @param title the primary line (`title2` / `label.strong`).
 * @param description the supporting line (`body3` / `label.neutral`).
 * @param iconTint the glyph colour for the icon fallback; defaults to `primary.normal`.
 * @param iconBackground the circle tint for the icon fallback; defaults to `primary.lighter`.
 * @param action optional content rendered below the copy with a `space5` gap above it.
 * @param useMascot show the 탱글 마스코트 (default) or the [icon] circle fallback.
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
    useMascot: Boolean = true,
) {
    StatusColumn(
        title = title,
        description = description,
        modifier = modifier,
        below = action,
    ) {
        if (useMascot) {
            StatusMascot()
        } else {
            StatusIconCircle(icon = icon, iconTint = iconTint, iconBackground = iconBackground)
        }
    }
}

@Preview(showBackground = true)
@Composable
private fun UntangleEmptyStateMascotPreview() {
    UntangleTheme {
        UntangleEmptyState(
            icon = Icons.Filled.WavingHand,
            title = "아직 할 일이 없어요",
            description = "머릿속에 떠오르는 걸 편하게 쏟아내 보세요",
            modifier = Modifier.fillMaxSize(),
        )
    }
}

@Preview(showBackground = true)
@Composable
private fun UntangleEmptyStateIconPreview() {
    UntangleTheme {
        UntangleEmptyState(
            icon = Icons.Filled.Inbox,
            title = "보관함이 비어 있어요",
            description = "나중에 다시 볼 일을 여기에 모아둘 수 있어요",
            modifier = Modifier.fillMaxSize(),
            useMascot = false,
        )
    }
}
