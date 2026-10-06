package com.untangle.core.designsystem.component

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.SnackbarData
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarVisuals
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.untangle.core.designsystem.theme.UntangleTheme

private val SnackbarMinHeight = 48.dp
private const val SNACKBAR_SHADOW_ALPHA = 0.1f

/** Figma Etc/Dialogue. 바깥 여백은 `SnackbarHost`를 두는 쪽이 정한다. */
@Composable
fun UntangleSnackbar(
    data: SnackbarData,
    modifier: Modifier = Modifier,
) {
    val colors = UntangleTheme.colors
    val dimens = UntangleTheme.dimens
    val typography = UntangleTheme.typography
    val shape = UntangleTheme.shapes.pill
    val shadowColor = colors.label.strong.copy(alpha = SNACKBAR_SHADOW_ALPHA)
    Row(
        modifier = modifier
            .shadow(dimens.popElevation, shape, ambientColor = shadowColor, spotColor = shadowColor)
            .background(colors.background.basic, shape)
            .border(dimens.hairline, colors.line.normal, shape)
            .heightIn(min = SnackbarMinHeight)
            .padding(start = dimens.space5, end = dimens.space4)
            .semantics(mergeDescendants = true) {},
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

@Preview(showBackground = true, backgroundColor = 0xFFF9F9FB)
@Composable
private fun UntangleSnackbarPreview() {
    val data = object : SnackbarData {
        override val visuals = object : SnackbarVisuals {
            override val message = "할 일을 삭제했어요"
            override val actionLabel: String? = "실행 취소"
            override val withDismissAction = false
            override val duration = SnackbarDuration.Short
        }

        override fun performAction() = Unit

        override fun dismiss() = Unit
    }
    UntangleTheme {
        UntangleSnackbar(data = data, modifier = Modifier.padding(8.dp))
    }
}
