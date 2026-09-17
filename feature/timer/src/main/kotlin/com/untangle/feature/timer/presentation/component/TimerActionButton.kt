package com.untangle.feature.timer.presentation.component

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.untangle.core.designsystem.component.pressScaleClickable
import com.untangle.core.designsystem.theme.UntangleTheme

/** 크기는 호출부가 [modifier]로 준다 — 이 화면의 버튼은 크기가 서로 다르다. */
@Composable
internal fun TimerActionButton(
    text: String,
    onClick: () -> Unit,
    background: Color,
    contentColor: Color,
    textStyle: TextStyle,
    modifier: Modifier = Modifier,
    shape: Shape = UntangleTheme.shapes.card,
    border: BorderStroke? = null,
) {
    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .pressScaleClickable(onClick = onClick)
            .clip(shape)
            .background(background)
            .then(if (border == null) Modifier else Modifier.border(border, shape)),
    ) {
        Text(text = text, style = textStyle, color = contentColor)
    }
}

@Preview(showBackground = true)
@Composable
private fun TimerActionButtonPreview() {
    UntangleTheme {
        Column(
            verticalArrangement = Arrangement.spacedBy(UntangleTheme.dimens.space3),
            modifier = Modifier
                .background(UntangleTheme.colors.background.gray)
                .padding(UntangleTheme.dimens.space4),
        ) {
            TimerActionButton(
                text = "시작",
                onClick = {},
                background = UntangleTheme.colors.primary.strong,
                contentColor = UntangleTheme.colors.staticWhite,
                textStyle = UntangleTheme.typography.button1,
                shape = UntangleTheme.shapes.pill,
                modifier = Modifier.size(width = 160.dp, height = 56.dp),
            )
            TimerActionButton(
                text = "추가 집중",
                onClick = {},
                background = UntangleTheme.colors.background.basic,
                contentColor = UntangleTheme.colors.label.neutral,
                textStyle = UntangleTheme.typography.button1,
                border = BorderStroke(
                    UntangleTheme.dimens.hairline,
                    UntangleTheme.colors.label.disable,
                ),
                modifier = Modifier.size(width = 160.dp, height = 52.dp),
            )
        }
    }
}
