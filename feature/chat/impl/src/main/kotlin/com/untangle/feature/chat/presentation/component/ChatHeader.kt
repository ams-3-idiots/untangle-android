package com.untangle.feature.chat.presentation.component

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.res.vectorResource
import com.untangle.core.designsystem.component.UntangleIconButton
import com.untangle.core.designsystem.component.UntangleIconButtonStyle
import com.untangle.core.designsystem.theme.UntangleTheme
import com.untangle.feature.chat.R
import com.untangle.feature.chat.presentation.contract.ChatContract

// 대화가 헤더 뒤로 흐려지며 지나가므로 버튼과 마스코트는 흰 바탕으로 그 위를 덮는다. 마스코트에는 클릭을 붙이지 않는다.
@Composable
internal fun ChatHeader(
    state: ChatContract.State,
    onIntent: (ChatContract.Intent) -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = UntangleTheme.colors
    Box(modifier = modifier.fillMaxWidth()) {
        if (state.undoVisible) {
            UntangleIconButton(
                icon = ImageVector.vectorResource(R.drawable.ic_chat_undo),
                onClick = { onIntent(ChatContract.Intent.RequestRestart) },
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .padding(start = UntangleTheme.dimens.gutter, top = UntangleTheme.dimens.space1)
                    .shadow(UntangleTheme.dimens.popElevation, CircleShape, ambientColor = colors.label.strong, spotColor = colors.label.strong)
                    .background(colors.background.basic, CircleShape),
                contentDescription = stringResource(R.string.chat_cd_refresh),
                style = UntangleIconButtonStyle.Plain,
                size = UntangleTheme.dimens.space10,
                enabled = !state.loading,
            )
        }
        ChatMascot(
            loading = state.loading,
            listening = state.voiceBar != null,
            modifier = Modifier
                .align(Alignment.TopCenter)
                .padding(top = UntangleTheme.dimens.space3),
        )
    }
}
