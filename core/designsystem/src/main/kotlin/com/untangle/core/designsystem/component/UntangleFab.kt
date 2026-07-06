package com.untangle.core.designsystem.component

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.untangle.core.designsystem.theme.UntangleTheme

/**
 * The Today FAB (DESIGN-SPEC(TEA-293) §5): 64dp primary circle with a white sparkles
 * glyph and a periwinkle glow shadow (primary-tinted). Opens the AI chat overlay.
 */
@Composable
fun UntangleFab(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    icon: ImageVector = Icons.Filled.AutoAwesome,
    contentDescription: String? = "AI 코플래너 열기",
) {
    val primary = UntangleTheme.colors.primary
    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .pressScaleClickable(onClick = onClick)
            .size(UntangleTheme.dimens.fabSize)
            .shadow(
                elevation = UntangleTheme.dimens.fabElevation,
                shape = CircleShape,
                spotColor = primary,
                ambientColor = primary,
            )
            .clip(CircleShape)
            .background(primary),
    ) {
        Icon(
            imageVector = icon,
            contentDescription = contentDescription,
            tint = UntangleTheme.colors.white,
            modifier = Modifier.size(24.dp),
        )
    }
}

@Preview(showBackground = true)
@Composable
private fun UntangleFabPreview() {
    UntangleTheme {
        UntangleFab(onClick = {}, modifier = Modifier.padding(12.dp))
    }
}
