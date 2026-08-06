package com.untangle.core.ui.component

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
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
            .padding(
                // 8 + (48 − 24) / 2 = 20 — 글리프 좌변이 화면 gutter와 맞는다(버튼 크기와 연동된 값).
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
            contentDescription = stringResource(R.string.ui_screen_header_cd_back),
            style = UntangleIconButtonStyle.Plain,
            size = BACK_BUTTON_SIZE,
            enabled = enabled,
        )
        Text(
            text = title,
            style = UntangleTheme.typography.title2,
            color = UntangleTheme.colors.label.strong,
        )
    }
}

/**
 * Material 최소 터치 타깃 48dp. 아톰이 글리프를 `size * 0.5f`로 그리므로 표준 24dp 글리프가 된다.
 * `dimens`의 48 슬롯(`iconTile`·`sendButton`)은 각각 아이콘 원·전송 버튼 의미라 여기 쓰지 않는다.
 */
private val BACK_BUTTON_SIZE = 48.dp
