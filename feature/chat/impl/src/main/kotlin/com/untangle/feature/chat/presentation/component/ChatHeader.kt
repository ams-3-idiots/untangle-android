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
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.res.vectorResource
import com.untangle.core.designsystem.component.TangleFace
import com.untangle.core.designsystem.component.UntangleIconButton
import com.untangle.core.designsystem.component.UntangleIconButtonStyle
import com.untangle.core.designsystem.theme.UntangleTheme
import com.untangle.feature.chat.R
import com.untangle.feature.chat.presentation.contract.ChatContract

// 대화가 헤더 뒤로 흐려지며 지나가므로 버튼·얼굴·이름은 흰 바탕으로 그 위를 덮는다. 탱글 얼굴과 이름에는 클릭을 붙이지 않는다.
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
                modifier = Modifier
                    .background(colors.background.basic, UntangleTheme.shapes.pill)
                    .padding(horizontal = UntangleTheme.dimens.space2, vertical = UntangleTheme.dimens.space1),
            )
        }
    }
}
