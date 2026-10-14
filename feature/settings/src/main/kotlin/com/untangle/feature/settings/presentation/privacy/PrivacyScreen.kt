package com.untangle.feature.settings.presentation.privacy

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.PrivacyTip
import androidx.compose.material.icons.outlined.Visibility
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import com.untangle.core.designsystem.theme.UntangleTheme
import com.untangle.core.ui.component.UntangleScreenHeader
import com.untangle.feature.settings.R
import com.untangle.feature.settings.presentation.LegalLinks
import com.untangle.feature.settings.presentation.component.ExternalLinkRow
import com.untangle.feature.settings.presentation.component.SettingsToggleRow

/**
 * 처리방침 링크와, 그 §5·§7이 "설정에서 거부할 수 있다"고 약속한 스위치는 **한 화면**에 있어야
 * 한다 — 약속을 읽은 자리에서 바로 그 스위치에 닿는다.
 */
@Composable
internal fun PrivacyScreen(
    state: PrivacyContract.State,
    onIntent: (PrivacyContract.Intent) -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = UntangleTheme.colors
    val dimens = UntangleTheme.dimens

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(colors.background.gray),
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding(),
        ) {
            UntangleScreenHeader(
                title = stringResource(R.string.settings_row_privacy),
                onBack = { onIntent(PrivacyContract.Intent.Back) },
            )

            ExternalLinkRow(
                title = stringResource(R.string.settings_privacy_policy_link),
                icon = Icons.Outlined.PrivacyTip,
                url = LegalLinks.PRIVACY_POLICY_URL,
                // 카드 밖 행이라 눌림 배경을 아래 토글 카드와 같은 모서리로 자른다.
                modifier = Modifier
                    .padding(horizontal = dimens.gutter, vertical = dimens.space2)
                    .clip(UntangleTheme.shapes.card),
            )

            SettingsToggleRow(
                title = stringResource(R.string.settings_session_recording_title),
                body = stringResource(R.string.settings_session_recording_caption),
                icon = Icons.Outlined.Visibility,
                checked = state.sessionRecordingEnabled,
                onCheckedChange = { onIntent(PrivacyContract.Intent.SetSessionRecording(it)) },
                modifier = Modifier.padding(horizontal = dimens.gutter, vertical = dimens.space2),
            )
        }
    }
}
