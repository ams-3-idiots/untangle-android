package com.untangle.core.designsystem.component

import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.outlined.RadioButtonUnchecked
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.Dp
import androidx.compose.foundation.clickable
import androidx.compose.foundation.shape.CircleShape
import com.untangle.core.designsystem.theme.UntangleTheme

/**
 * Toggleable check circle (DESIGN-SPEC §1/§2). Unchecked = hollow ring in the muted
 * `checkUnchecked` tone; checked = filled sage `CheckCircle`. 20dp by default; tapping
 * anywhere on it fires [onToggle].
 */
@Composable
fun CheckCircle(
    checked: Boolean,
    onToggle: () -> Unit,
    modifier: Modifier = Modifier,
    size: Dp = UntangleTheme.dimens.checkCircle,
) {
    Icon(
        imageVector = if (checked) Icons.Filled.CheckCircle else Icons.Outlined.RadioButtonUnchecked,
        contentDescription = if (checked) "완료됨" else "미완료",
        tint = if (checked) UntangleTheme.colors.checkChecked else UntangleTheme.colors.checkUnchecked,
        modifier = modifier
            .clip(CircleShape)
            .clickable(role = Role.Checkbox, onClick = onToggle)
            .size(size),
    )
}
