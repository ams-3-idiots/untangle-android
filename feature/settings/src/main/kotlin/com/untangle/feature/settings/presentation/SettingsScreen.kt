package com.untangle.feature.settings.presentation

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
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
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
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

/**
 * Feedback category labels for the report modal. **Index-aligned** with
 * [com.untangle.feature.settings.domain.model.ReportType] declaration order — the sheet emits the
 * picked option's index and the ViewModel resolves it back via `ReportType.entries[index]`.
 */
internal val FEEDBACK_TYPE_OPTIONS = listOf(
    "부정확",          // INACCURATE
    "불완전한 응답",    // INCOMPLETE_RESPONSE
    "콘텐츠 신고",      // CONTENT_REPORT
    "기타",            // OTHER
)

private const val REPORT_NOTICE =
    "제출 시 작성 내용이 Untangle 서버로 전송되어 서비스 개선과 안전을 위해 검토됩니다."

/**
 * Stateless settings screen (#91). Renders purely from [state] and hoists every input through
 * [onIntent]. A minimal screen: a back header, a "피드백 보내기" row that opens the shared
 * [UntangleReportSheet], 문의/약관/개인정보 처리방침 external-link rows (#170), destructive
 * 로그아웃 / 계정 삭제 rows (#150), and an app-version caption pinned to the bottom.
 *
 * 행 묶음은 성격순이다 — 지원(피드백·문의) → 법적 문서(약관·처리방침) → destructive(로그아웃·삭제).
 * 법적 문서 두 행이 여기 있어야 **로그인한 사용자도 앱 안에서** 약관·처리방침에 닿는다(로그인 화면의
 * 동의 고지는 로그인 전에만 보인다 — Apple 5.1.1(i)).
 *
 * Both destructive rows gate on a confirm dialog whose open/closed flag is screen-local
 * ([remember]) rather than MVI state — it is pure view affordance with no reducer meaning.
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
            SettingsHeader(onBack = { onIntent(SettingsContract.Intent.Back) })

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

            LogoutRow(
                onClick = { showLogoutDialog = true },
                modifier = Modifier.padding(horizontal = dimens.gutter, vertical = dimens.space2),
            )

            DeleteAccountRow(
                // 진행 중이면 탭을 흘려보내 두 번째 DELETE를 막는다(ViewModel도 같은 가드를
                // 갖지만, 다이얼로그를 다시 띄우지 않는 편이 화면상 자연스럽다).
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

/** Top header: back button + "설정" title. */
@Composable
private fun SettingsHeader(onBack: () -> Unit) {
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
        )
        Text(
            text = "설정",
            style = UntangleTheme.typography.title2,
            color = colors.label.strong,
        )
    }
}

/** The single "피드백 보내기" list row (opens the report modal). */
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

/**
 * 앱 밖 문서·채널로 나가는 링크 행(#170) — 문의하기 / 이용약관 / 개인정보 처리방침이 공유한다.
 * 시각 형상은 [FeedbackRow]와 같다(leading 아이콘 + 제목 + chevron).
 *
 * 열기는 플랫폼 [androidx.compose.ui.platform.UriHandler]에 위임한다 — 피처가 `Intent`를 모르는 것이
 * 이 저장소 규약이고, 로그인 화면의 `LinkAnnotation.Url`도 같은 핸들러를 쓴다(#113).
 */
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
        // openUri는 처리할 앱이 없으면 던진다(브라우저가 비활성화된 기기 등). 법적 문서로 가는 길에서
        // 크래시가 나는 것이 최악이라 삼킨다 — 열리지 않을 뿐 화면은 그대로 남는다.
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

/** The "로그아웃" list row — destructive tone, no chevron (opens the confirm dialog). */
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

/**
 * The "계정 삭제" list row (#150) — same destructive tone as [LogoutRow], no chevron (opens the
 * confirm dialog). While a deletion is in flight [enabled] is `false`: the row dims to the
 * disabled label token and the caller swallows the tap, so a second `DELETE me` cannot be fired.
 */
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

/** "버전 x.y" caption resolved from the platform's [android.content.pm.PackageManager]. */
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
