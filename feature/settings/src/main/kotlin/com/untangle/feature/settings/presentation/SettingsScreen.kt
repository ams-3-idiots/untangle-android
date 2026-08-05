package com.untangle.feature.settings.presentation

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.filled.Logout
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.outlined.Feedback
import androidx.compose.material.icons.outlined.PrivacyTip
import androidx.compose.material.icons.outlined.Visibility
import androidx.compose.material3.Icon
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import com.untangle.core.common.legal.LegalLinks
import com.untangle.core.designsystem.component.UntangleCard
import com.untangle.core.designsystem.component.UntangleDialog
import com.untangle.core.designsystem.component.UntangleIconButton
import com.untangle.core.designsystem.component.UntangleIconButtonStyle
import com.untangle.core.designsystem.icon.UntangleIcons
import com.untangle.core.designsystem.theme.UntangleTheme
import com.untangle.core.ui.component.UntangleReportSheet

/** Report modal labels — **index-aligned** with `ReportType` declaration order(`entries[index]` 해석). */
internal val FEEDBACK_TYPE_OPTIONS = listOf(
    "부정확",          // INACCURATE
    "불완전한 응답",    // INCOMPLETE_RESPONSE
    "콘텐츠 신고",      // CONTENT_REPORT
    "기타",            // OTHER
)

private const val REPORT_NOTICE =
    "제출 시 작성 내용이 Untangle 서버로 전송되어 서비스 개선과 안전을 위해 검토됩니다."

private const val RECORDING_CAPTION =
    "앱 화면과 조작을 기록해 사용성 개선에 사용해요. 끄면 이후로는 수집하지 않아요 " +
        "(끄기 전에 수집된 기록은 남아 있어요)."

/**
 * Stateless settings screen(행 묶음 성격순: 지원 → 법적 문서 → destructive). 법적 문서 두 행이
 * 여기 있어야 **로그인한 사용자도 앱 안에서** 약관·처리방침에 닿는다(Apple 5.1.1(i) — 로그인
 * 화면 고지는 로그인 전에만 보인다). 확인 다이얼로그 플래그는 reducer 의미 없는 view
 * affordance라 screen-local [remember].
 */
@Composable
internal fun SettingsScreen(
    state: SettingsContract.State,
    onIntent: (SettingsContract.Intent) -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = UntangleTheme.colors
    val dimens = UntangleTheme.dimens
    val typography = UntangleTheme.typography

    var showLogoutDialog by remember { mutableStateOf(false) }
    var showDeleteAccountDialog by remember { mutableStateOf(false) }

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
            SettingsHeader(
                onBack = { onIntent(SettingsContract.Intent.Back) },
                // 삭제 in-flight 중 이탈은 `DELETE me` 왕복을 자른다 — 서버가 이미 처리했으면
                // 기기에만 데이터가 남는다(최종 가드는 ViewModel).
                enabled = !state.isDeletingAccount,
            )

            FeedbackRow(
                onClick = { onIntent(SettingsContract.Intent.OpenReportSheet) },
                modifier = Modifier.padding(horizontal = dimens.gutter, vertical = dimens.space2),
            )

            ExternalLinkRow(
                title = "문의하기",
                icon = UntangleIcons.Message,
                url = LegalLinks.CONTACT_URL,
                modifier = Modifier.padding(horizontal = dimens.gutter, vertical = dimens.space2),
            )

            ExternalLinkRow(
                title = "이용약관",
                icon = Icons.Outlined.Description,
                url = LegalLinks.TERMS_OF_SERVICE_URL,
                modifier = Modifier.padding(horizontal = dimens.gutter, vertical = dimens.space2),
            )

            ExternalLinkRow(
                title = "개인정보 처리방침",
                icon = Icons.Outlined.PrivacyTip,
                url = LegalLinks.PRIVACY_POLICY_URL,
                modifier = Modifier.padding(horizontal = dimens.gutter, vertical = dimens.space2),
            )

            // 처리방침 바로 아래 — §5·§7이 "설정에서 거부할 수 있다"고 약속한 그 스위치라,
            // 방금 그 문장을 읽고 온 자리에 둔다.
            SessionRecordingRow(
                enabled = state.sessionRecordingEnabled,
                onToggle = { onIntent(SettingsContract.Intent.SetSessionRecording(it)) },
                modifier = Modifier.padding(horizontal = dimens.gutter, vertical = dimens.space2),
            )

            LogoutRow(
                onClick = { showLogoutDialog = true },
                modifier = Modifier.padding(horizontal = dimens.gutter, vertical = dimens.space2),
            )

            DeleteAccountRow(
                // 진행 중 탭은 흘려보낸다 — 최종 가드는 ViewModel이지만 다이얼로그 재노출이 없는 편이 자연스럽다.
                onClick = { if (!state.isDeletingAccount) showDeleteAccountDialog = true },
                enabled = !state.isDeletingAccount,
                modifier = Modifier.padding(horizontal = dimens.gutter, vertical = dimens.space2),
            )

            Spacer(Modifier.weight(1f))

            Text(
                text = appVersionCaption(),
                style = typography.caption1,
                color = colors.label.neutral,
                modifier = Modifier
                    .fillMaxWidth()
                    .navigationBarsPadding()
                    .padding(bottom = dimens.space5),
                textAlign = androidx.compose.ui.text.style.TextAlign.Center,
            )
        }
    }

    if (state.isReportSheetOpen) {
        UntangleReportSheet(
            title = "피드백 보내기",
            typeOptions = FEEDBACK_TYPE_OPTIONS,
            notice = REPORT_NOTICE,
            onSubmit = { typeIndex, detailText ->
                onIntent(SettingsContract.Intent.SubmitFeedback(typeIndex, detailText))
            },
            onDismissRequest = { onIntent(SettingsContract.Intent.CloseReportSheet) },
        )
    }

    if (showLogoutDialog) {
        UntangleDialog(
            title = "로그아웃할까요?",
            text = "다시 사용하려면 Google 로그인이 필요해요.",
            confirmLabel = "로그아웃",
            destructive = true,
            onConfirm = {
                showLogoutDialog = false
                onIntent(SettingsContract.Intent.Logout)
            },
            onDismissRequest = { showLogoutDialog = false },
        )
    }

    if (showDeleteAccountDialog) {
        UntangleDialog(
            title = "계정을 삭제할까요?",
            text = "모든 할 일과 기록이 영구 삭제되며 되돌릴 수 없어요.",
            confirmLabel = "계정 삭제",
            destructive = true,
            onConfirm = {
                showDeleteAccountDialog = false
                onIntent(SettingsContract.Intent.DeleteAccount)
            },
            onDismissRequest = { showDeleteAccountDialog = false },
        )
    }
}

@Composable
private fun SettingsHeader(
    onBack: () -> Unit,
    enabled: Boolean,
) {
    val colors = UntangleTheme.colors
    val dimens = UntangleTheme.dimens

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = dimens.space2, end = dimens.gutter, top = dimens.space3, bottom = dimens.space3),
        horizontalArrangement = Arrangement.spacedBy(dimens.space1),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        UntangleIconButton(
            icon = Icons.AutoMirrored.Filled.ArrowBack,
            onClick = onBack,
            contentDescription = "뒤로",
            style = UntangleIconButtonStyle.Plain,
            enabled = enabled,
        )
        Text(
            text = "설정",
            style = UntangleTheme.typography.title2,
            color = colors.label.strong,
        )
    }
}

@Composable
private fun FeedbackRow(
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
                imageVector = Icons.Outlined.Feedback,
                contentDescription = null,
                tint = colors.label.neutral,
                modifier = Modifier.size(dimens.avatar),
            )
            Spacer(Modifier.width(dimens.space3))
            Text(
                text = "피드백 보내기",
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
private fun ExternalLinkRow(
    title: String,
    icon: ImageVector,
    url: String,
    modifier: Modifier = Modifier,
) {
    val colors = UntangleTheme.colors
    val dimens = UntangleTheme.dimens
    val uriHandler = LocalUriHandler.current

    UntangleCard(
        // openUri는 처리할 앱이 없으면 던진다 — 법적 문서로 가는 길의 크래시가 최악이라 삼킨다(무음 실패 허용).
        onClick = { runCatching { uriHandler.openUri(url) } },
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

/**
 * 화면 이용 기록(세션 리플레이) 거부 스위치. 제목은 **개인정보 처리방침 §2-가의 항목명 그대로**다 —
 * "사용성 분석" 같은 넓은 이름은 GA4·크래시 수집까지 끄는 것으로 읽히는데, 이 스위치가 끄는 것은
 * 화면 기록 하나뿐이다.
 *
 * 캡션이 "끄기 전 기록은 남는다"를 밝히는 이유: SDK에 회수 API가 없어 끄기 전에 수집·업로드된
 * 세션은 그대로 남는다. 스위치가 과거까지 지운다고 읽히면 그건 우리가 지키지 못할 약속이다.
 */
@Composable
private fun SessionRecordingRow(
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
                    text = "화면 이용 기록",
                    style = UntangleTheme.typography.body1,
                    color = colors.label.strong,
                )
                Spacer(Modifier.height(dimens.space1))
                Text(
                    text = RECORDING_CAPTION,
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

@Composable
private fun LogoutRow(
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
                imageVector = Icons.AutoMirrored.Filled.Logout,
                contentDescription = null,
                tint = colors.priorityHigh.strong,
                modifier = Modifier.size(dimens.avatar),
            )
            Spacer(Modifier.width(dimens.space3))
            Text(
                text = "로그아웃",
                style = UntangleTheme.typography.body1,
                color = colors.priorityHigh.strong,
                modifier = Modifier.weight(1f),
            )
        }
    }
}

/** "계정 삭제" 행 — [enabled]=false(삭제 진행 중)면 뮤트되고 호출부가 탭을 흘려보낸다. */
@Composable
private fun DeleteAccountRow(
    onClick: () -> Unit,
    enabled: Boolean,
    modifier: Modifier = Modifier,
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
                imageVector = UntangleIcons.Trash,
                contentDescription = null,
                tint = contentColor,
                modifier = Modifier.size(dimens.avatar),
            )
            Spacer(Modifier.width(dimens.space3))
            Text(
                text = "계정 삭제",
                style = UntangleTheme.typography.body1,
                color = contentColor,
                modifier = Modifier.weight(1f),
            )
        }
    }
}

@Composable
private fun appVersionCaption(): String {
    val context = LocalContext.current
    val versionName = remember(context) {
        runCatching {
            context.packageManager.getPackageInfo(context.packageName, 0).versionName
        }.getOrNull().orEmpty()
    }
    return if (versionName.isBlank()) "" else "버전 $versionName"
}
