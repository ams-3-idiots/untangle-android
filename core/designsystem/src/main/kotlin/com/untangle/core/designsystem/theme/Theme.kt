package com.untangle.core.designsystem.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable

/**
 * Minimal Material3 wrapper. The app and every feature theme through this.
 * core-foundation-engineer expands this with color/typography schemes.
 */
@Composable
fun UntangleTheme(
    content: @Composable () -> Unit,
) {
    MaterialTheme(
        content = content,
    )
}
