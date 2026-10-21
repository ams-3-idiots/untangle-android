package com.untangle.core.designsystem.component

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.untangle.core.designsystem.icon.UntangleIcons
import com.untangle.core.designsystem.theme.UntangleTheme

private val HeaderActionButtonSize = 44.dp

/** [UntangleIconButton]과 달리 글리프가 버튼의 절반이 아니라 24dp이고 그림자가 있다. 그림자는 Figma의 `0 6 24 rgba(26,26,36,0.1)`을 [Modifier.shadow] 고도로 근사한 값이다. */
@Composable
fun UntangleHeaderActionButton(
    icon: ImageVector,
    contentDescription: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    UntangleHeaderActionButton(contentDescription = contentDescription, onClick = onClick, modifier = modifier) {
        UntangleHeaderActionIcon(icon)
    }
}

/** 글리프를 애니메이션으로 바꾸는 버튼용이다. [content]에는 [UntangleHeaderActionIcon]을 두고, 라벨은 버튼이 읽는다. */
@Composable
fun UntangleHeaderActionButton(
    contentDescription: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    val colors = UntangleTheme.colors
    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .size(HeaderActionButtonSize)
            .pressScaleClickable(onClick = onClick)
            .semantics { this.contentDescription = contentDescription }
            .shadow(
                elevation = UntangleTheme.dimens.popElevation,
                shape = CircleShape,
                ambientColor = colors.label.strong,
                spotColor = colors.label.strong,
            )
            .background(colors.background.basic, CircleShape),
    ) {
        content()
    }
}

@Composable
fun UntangleHeaderActionIcon(icon: ImageVector, modifier: Modifier = Modifier) {
    Icon(
        imageVector = icon,
        contentDescription = null,
        tint = UntangleTheme.colors.label.strong,
        modifier = modifier.size(UntangleIconSize.large),
    )
}

@Preview(showBackground = true)
@Composable
private fun UntangleHeaderActionButtonPreview() {
    UntangleTheme {
        Row(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.padding(16.dp),
        ) {
            UntangleHeaderActionButton(
                icon = UntangleIcons.MeatballHorizontal,
                contentDescription = "메뉴",
                onClick = {},
            )
            UntangleHeaderActionButton(
                icon = UntangleIcons.Plus,
                contentDescription = "추가",
                onClick = {},
            )
        }
    }
}
