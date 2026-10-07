package com.untangle.core.ui.component

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.untangle.core.designsystem.component.TangleFace
import com.untangle.core.designsystem.component.UntangleIconCircle
import com.untangle.core.designsystem.theme.UntangleTheme

private val MascotSize = 100.dp
private val IconCircleSize = 72.dp

@Composable
internal fun StatusColumn(
    title: String,
    description: String,
    modifier: Modifier = Modifier,
    below: (@Composable () -> Unit)? = null,
    illustration: @Composable () -> Unit,
) {
    val colors = UntangleTheme.colors
    val typography = UntangleTheme.typography
    val dimens = UntangleTheme.dimens
    Column(
        modifier = modifier.padding(horizontal = dimens.gutter),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        illustration()
        Spacer(Modifier.height(dimens.space5))
        Text(
            text = title,
            style = typography.title2,
            color = colors.label.strong,
            textAlign = TextAlign.Center,
        )
        Spacer(Modifier.height(dimens.space2))
        Text(
            text = description,
            style = typography.body3,
            color = colors.label.neutral,
            textAlign = TextAlign.Center,
        )
        if (below != null) {
            Spacer(Modifier.height(dimens.space5))
            below()
        }
    }
}

/** [TangleFace]는 정사각을 채우므로 원형 클립은 호출부 몫이다. */
@Composable
internal fun StatusMascot(eyesUp: Boolean = true) {
    TangleFace(
        eyesUp = eyesUp,
        modifier = Modifier.clip(CircleShape),
        size = MascotSize,
    )
}

@Composable
internal fun StatusIconCircle(
    icon: ImageVector,
    iconTint: Color,
    iconBackground: Color,
) {
    UntangleIconCircle(
        backgroundColor = iconBackground,
        contentColor = iconTint,
        size = IconCircleSize,
    ) {
        Icon(imageVector = icon, contentDescription = null)
    }
}
