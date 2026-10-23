package com.untangle.feature.chat.presentation.component

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.res.vectorResource
import com.untangle.core.designsystem.component.TangleFace
import com.untangle.core.designsystem.component.UntangleIconButton
import com.untangle.core.designsystem.component.UntangleIconButtonStyle
import com.untangle.core.designsystem.theme.UntangleTheme
import com.untangle.feature.chat.R
import com.untangle.feature.chat.presentation.contract.ChatContract

// 목록 밖에 두어야 스크롤해도 자리를 지킨다. 탱글 얼굴과 이름에는 클릭을 붙이지 않는다.
@Composable
internal fun ChatHeader(state: ChatContract.State, onIntent: (ChatContract.Intent) -> Unit) {
    val colors = UntangleTheme.colors
    Box(modifier = Modifier.fillMaxWidth()) {
        if (state.undoVisible) {
            UntangleIconButton(
                icon = ImageVector.vectorResource(R.drawable.ic_chat_undo),
                onClick = { onIntent(ChatContract.Intent.RequestRestart) },
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .padding(start = UntangleTheme.dimens.space5, top = UntangleTheme.dimens.space1),
                contentDescription = stringResource(R.string.chat_cd_refresh),
                style = UntangleIconButtonStyle.Plain,
                size = UntangleTheme.dimens.space12,
                enabled = !state.loading,
            )
        }
        Column(
            modifier = Modifier
                .align(Alignment.TopCenter)
                .padding(top = UntangleTheme.dimens.space1),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(UntangleTheme.dimens.space1),
        ) {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .size(UntangleTheme.dimens.space10)
                    .clip(CircleShape)
                    .background(colors.background.basic)
                    .border(UntangleTheme.dimens.hairline, colors.line.grid, CircleShape),
            ) {
                TangleFace(eyesUp = true, modifier = Modifier.clip(CircleShape), size = UntangleTheme.dimens.space7)
            }
            Text(
                text = stringResource(R.string.chat_header_name),
                style = UntangleTheme.typography.caption1,
                color = colors.label.neutral,
            )
        }
    }
}
