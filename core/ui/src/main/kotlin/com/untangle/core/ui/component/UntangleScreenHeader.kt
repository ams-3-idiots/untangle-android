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
import com.untangle.core.designsystem.component.UntangleIconButton
import com.untangle.core.designsystem.component.UntangleIconButtonStyle
import com.untangle.core.designsystem.icon.UntangleIcons
import com.untangle.core.designsystem.theme.UntangleTheme
import com.untangle.core.ui.R

/**
 * 백스택 목적지 상단 헤더 — 뒤로가기 + 제목. 보관함·설정·개인정보 처리가 공유한다.
 *
 * 세 화면이 같은 Row를 각자 복제하고 있었고(설정만 Material `ArrowBack`을 써 글리프까지
 * 갈렸다) 개인정보 화면이 3번째 소비자가 되면서 공유 자리로 올렸다.
 *
 * @param enabled `false`면 뒤로가기를 막는다 — 계정 삭제처럼 왕복 중 이탈이 서버·기기 상태를
 * 갈라놓는 화면용. 제목은 그대로 둔다(화면이 어디인지는 계속 읽혀야 한다).
 */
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
            contentDescription = stringResource(R.string.ui_screen_header_cd_back),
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
