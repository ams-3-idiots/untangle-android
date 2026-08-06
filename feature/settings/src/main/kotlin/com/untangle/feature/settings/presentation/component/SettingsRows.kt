package com.untangle.feature.settings.presentation.component

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.outlined.Visibility
import androidx.compose.material3.Icon
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.stringResource
import com.untangle.core.designsystem.component.UntangleCard
import com.untangle.core.designsystem.theme.UntangleTheme
import com.untangle.feature.settings.R

/**
 * 설정 계층의 기본 행 — 아이콘 + 제목 + chevron. 목적지가 앱 안이든 밖이든 같은 모양이라
 * 한 컴포저블이 그린다(하위 화면 진입·모달 열기·외부 링크).
 */
@Composable
internal fun SettingsNavRow(
    title: String,
    icon: ImageVector,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = UntangleTheme.colors
    val dimens = UntangleTheme.dimens

    UntangleCard(
        onClick = onClick,
        modifier = modifier.fillMaxWidth(),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = colors.label.neutral,
                modifier = Modifier.size(dimens.avatar),
            )
            Spacer(Modifier.width(dimens.space3))
            Text(
                text = title,
                style = UntangleTheme.typography.body1,
                color = colors.label.strong,
                modifier = Modifier.weight(1f),
            )
            Icon(
                imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                contentDescription = null,
                tint = colors.label.alternative,
            )
        }
    }
}

/** 외부 링크 행 — 열기는 플랫폼 `UriHandler` 위임(피처가 `Intent`를 모르는 저장소 규약). */
@Composable
internal fun ExternalLinkRow(
    title: String,
    icon: ImageVector,
    url: String,
    modifier: Modifier = Modifier,
) {
    val uriHandler = LocalUriHandler.current

    SettingsNavRow(
        title = title,
        icon = icon,
        // openUri는 처리할 앱이 없으면 던진다 — 법적 문서로 가는 길의 크래시가 최악이라 삼킨다(무음 실패 허용).
        onClick = { runCatching { uriHandler.openUri(url) } },
        modifier = modifier,
    )
}

/** 화면 이용 기록(세션 리플레이) 거부 스위치 — 캡션 문구의 근거는 그 문자열 리소스에 있다. */
@Composable
internal fun SessionRecordingRow(
    enabled: Boolean,
    onToggle: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = UntangleTheme.colors
    val dimens = UntangleTheme.dimens

    UntangleCard(
        onClick = { onToggle(!enabled) },
        modifier = modifier.fillMaxWidth(),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(
                imageVector = Icons.Outlined.Visibility,
                contentDescription = null,
                tint = colors.label.neutral,
                modifier = Modifier.size(dimens.avatar),
            )
            Spacer(Modifier.width(dimens.space3))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = stringResource(R.string.settings_session_recording_title),
                    style = UntangleTheme.typography.body1,
                    color = colors.label.strong,
                )
                Spacer(Modifier.height(dimens.space1))
                Text(
                    text = stringResource(R.string.settings_session_recording_caption),
                    style = UntangleTheme.typography.caption1,
                    color = colors.label.neutral,
                )
            }
            Spacer(Modifier.width(dimens.space3))
            Switch(
                checked = enabled,
                onCheckedChange = onToggle,
                // M3-native 위젯은 호출부가 색을 명시한다(브랜드 색은 ColorScheme를 지나지 않는다).
                colors = SwitchDefaults.colors(
                    checkedThumbColor = colors.staticWhite,
                    checkedTrackColor = colors.primary.normal,
                    checkedBorderColor = Color.Transparent,
                    uncheckedThumbColor = colors.staticWhite,
                    uncheckedTrackColor = colors.label.disable,
                    uncheckedBorderColor = Color.Transparent,
                ),
            )
        }
    }
}

/**
 * 되돌릴 수 없는 동작 행(로그아웃·계정 삭제) — danger 틴트에 chevron 없음(이동이 아니라 실행).
 * [enabled]=false면 뮤트되고 호출부가 탭을 흘려보낸다.
 */
@Composable
internal fun DangerActionRow(
    title: String,
    icon: ImageVector,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) {
    val colors = UntangleTheme.colors
    val dimens = UntangleTheme.dimens
    val contentColor = if (enabled) colors.priorityHigh.strong else colors.label.disable

    UntangleCard(
        onClick = onClick,
        modifier = modifier.fillMaxWidth(),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = contentColor,
                modifier = Modifier.size(dimens.avatar),
            )
            Spacer(Modifier.width(dimens.space3))
            Text(
                text = title,
                style = UntangleTheme.typography.body1,
                color = contentColor,
                modifier = Modifier.weight(1f),
            )
        }
    }
}
