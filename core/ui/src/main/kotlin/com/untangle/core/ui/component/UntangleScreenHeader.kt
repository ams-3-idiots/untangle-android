package com.untangle.core.ui.component

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.untangle.core.designsystem.component.UntangleIconButton
import com.untangle.core.designsystem.component.UntangleIconButtonStyle
import com.untangle.core.designsystem.icon.UntangleIcons
import com.untangle.core.designsystem.theme.UntangleTheme
import com.untangle.core.ui.R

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
            .height(HEADER_HEIGHT)
            .padding(
                start = dimens.space3,
                end = dimens.gutter,
            ),
        horizontalArrangement = Arrangement.spacedBy(dimens.space1),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        UntangleIconButton(
            icon = UntangleIcons.ArrowLeft,
            onClick = onBack,
            contentDescription = stringResource(R.string.ui_screen_header_cd_back),
            style = UntangleIconButtonStyle.Plain,
            size = dimens.space12,
            enabled = enabled,
        )
        Text(
            text = title,
            style = UntangleTheme.typography.title2,
            color = UntangleTheme.colors.label.strong,
        )
    }
}

private val HEADER_HEIGHT = 84.dp
