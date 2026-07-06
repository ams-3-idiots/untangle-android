package com.untangle.core.designsystem.component

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.untangle.core.designsystem.theme.UntangleTheme

/**
 * Untangle's circular checkbox (TEA-293 atom restructure — renamed from `CheckCircle`,
 * rendering unchanged): unchecked = hollow ring with a 2dp `checkUnchecked` border;
 * checked = `checkChecked` (primary) filled disc with a white check glyph.
 * 28dp by default; tapping anywhere on it fires [onToggle].
 */
@Composable
fun UntangleCheckbox(
    checked: Boolean,
    onToggle: () -> Unit,
    modifier: Modifier = Modifier,
    size: Dp = UntangleTheme.dimens.checkCircle,
) {
    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .size(size)
            .clip(CircleShape)
            .clickable(role = Role.Checkbox, onClick = onToggle)
            .semantics { contentDescription = if (checked) "완료됨" else "미완료" }
            .then(
                if (checked) {
                    Modifier.background(UntangleTheme.colors.checkChecked)
                } else {
                    Modifier.border(2.dp, UntangleTheme.colors.checkUnchecked, CircleShape)
                },
            ),
    ) {
        if (checked) {
            Icon(
                imageVector = Icons.Filled.Check,
                contentDescription = null,
                tint = UntangleTheme.colors.white,
                modifier = Modifier.size(size * 0.6f),
            )
        }
    }
}

@Preview(showBackground = true)
@Composable
private fun UntangleCheckboxPreview() {
    UntangleTheme {
        Row(modifier = Modifier.padding(8.dp)) {
            UntangleCheckbox(checked = false, onToggle = {})
            UntangleCheckbox(checked = true, onToggle = {}, modifier = Modifier.padding(start = 8.dp))
        }
    }
}
