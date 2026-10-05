package com.untangle.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.SnackbarData
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.untangle.core.designsystem.theme.UntangleTheme

private val SnackbarShape = RoundedCornerShape(24.dp)
private val SnackbarMinHeight = 48.dp
private const val SNACKBAR_SHADOW_ALPHA = 0.1f

/** Figma Etc/Dialogue. 바깥 여백(좌우 16, 하단 바 위 12)은 `SnackbarHost`를 두는 쪽이 정한다. */
@Composable
internal fun UntangleSnackbar(
    data: SnackbarData,
    modifier: Modifier = Modifier,
) {
    val colors = UntangleTheme.colors
    val dimens = UntangleTheme.dimens
    val typography = UntangleTheme.typography
    val shadowColor = colors.label.strong.copy(alpha = SNACKBAR_SHADOW_ALPHA)
    Row(
        modifier = modifier
            .shadow(dimens.popElevation, SnackbarShape, ambientColor = shadowColor, spotColor = shadowColor)
            .background(colors.background.basic, SnackbarShape)
            .heightIn(min = SnackbarMinHeight)
            .padding(start = dimens.space5, end = dimens.space4)
            .semantics(mergeDescendants = true) { liveRegion = LiveRegionMode.Polite },
        horizontalArrangement = Arrangement.spacedBy(dimens.space3),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = data.visuals.message,
            style = typography.body3,
            color = colors.label.strong,
            modifier = Modifier
                .weight(1f)
                .padding(vertical = dimens.space3),
        )
        data.visuals.actionLabel?.let { actionLabel ->
            Text(
                text = actionLabel,
                style = typography.subtitle2,
                color = colors.primary.strong,
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .clickable(role = Role.Button, onClick = data::performAction),
            )
        }
    }
}
