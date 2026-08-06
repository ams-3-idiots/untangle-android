package com.untangle.core.ui.component

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import com.untangle.core.designsystem.component.UntangleIconButton
import com.untangle.core.designsystem.component.UntangleIconButtonStyle
import com.untangle.core.designsystem.icon.UntangleIcons
import com.untangle.core.designsystem.theme.UntangleTheme

@Composable
fun UntangleScreenHeader(
    title: String,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) {
    val dimens = UntangleTheme.dimens
    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(
                start = dimens.space2,
                end = dimens.gutter,
                top = dimens.space3,
                bottom = dimens.space3,
            ),
        horizontalArrangement = Arrangement.spacedBy(dimens.space1),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        UntangleIconButton(
            icon = UntangleIcons.ArrowLeft,
            onClick = onBack,
            contentDescription = "뒤로",
            style = UntangleIconButtonStyle.Plain,
            enabled = enabled,
        )
        Text(
            text = title,
            style = UntangleTheme.typography.title2,
            color = UntangleTheme.colors.label.strong,
        )
    }
}
