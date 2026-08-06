package com.untangle.feature.settings.presentation

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Logout
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.outlined.Feedback
import androidx.compose.material.icons.outlined.PrivacyTip
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import com.untangle.core.common.legal.LegalLinks
import com.untangle.core.designsystem.component.UntangleDialog
import com.untangle.core.designsystem.icon.UntangleIcons
import com.untangle.core.designsystem.theme.UntangleTheme
import com.untangle.core.ui.component.UntangleReportSheet
import com.untangle.core.ui.component.UntangleScreenHeader
import com.untangle.feature.settings.presentation.component.DangerActionRow
import com.untangle.feature.settings.presentation.component.ExternalLinkRow
import com.untangle.feature.settings.presentation.component.SettingsNavRow

/** Report modal labels — **index-aligned** with `ReportType` declaration order(`entries[index]` 해석). */
internal val FEEDBACK_TYPE_OPTIONS = listOf(
    "부정확",          // INACCURATE
    "불완전한 응답",    // INCOMPLETE_RESPONSE
    "콘텐츠 신고",      // CONTENT_REPORT
    "기타",            // OTHER
)

private const val REPORT_NOTICE =
    "제출 시 작성 내용이 Untangle 서버로 전송되어 서비스 개선과 안전을 위해 검토됩니다."

/**
 * Stateless settings screen(행 묶음 성격순: 지원 → 법적 문서 → destructive). 이용약관이 여기
 * 남는 이유는 **로그인한 사용자도 앱 안에서** 약관에 닿아야 하기 때문이다(Apple 5.1.1(i) —
 * 로그인 화면 고지는 로그인 전에만 보인다). 처리방침은 같은 이유로 앱 안에 있되 "개인정보
 * 처리" 화면에 있다 — 거부 스위치와 한 화면이어야 §5·§7의 약속이 읽은 자리에서 닿는다.
 * 확인 다이얼로그 플래그는 reducer 의미 없는 view affordance라 screen-local [remember].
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

    val rowModifier = Modifier.padding(horizontal = dimens.gutter, vertical = dimens.space2)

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
                title = "설정",
                onBack = { onIntent(SettingsContract.Intent.Back) },
                // 삭제 in-flight 중 이탈은 `DELETE me` 왕복을 자른다 — 서버가 이미 처리했으면
                // 기기에만 데이터가 남는다(최종 가드는 ViewModel).
                enabled = !state.isDeletingAccount,
            )

            SettingsNavRow(
                title = "피드백 보내기",
                icon = Icons.Outlined.Feedback,
                onClick = { onIntent(SettingsContract.Intent.OpenReportSheet) },
                modifier = rowModifier,
            )

            ExternalLinkRow(
                title = "문의하기",
                icon = UntangleIcons.Message,
                url = LegalLinks.CONTACT_URL,
                modifier = rowModifier,
            )

            ExternalLinkRow(
                title = "이용약관",
                icon = Icons.Outlined.Description,
                url = LegalLinks.TERMS_OF_SERVICE_URL,
                modifier = rowModifier,
            )

            SettingsNavRow(
                title = "개인정보 처리",
                icon = Icons.Outlined.PrivacyTip,
                onClick = { onIntent(SettingsContract.Intent.OpenPrivacy) },
                modifier = rowModifier,
            )

            DangerActionRow(
                title = "로그아웃",
                icon = Icons.AutoMirrored.Filled.Logout,
                onClick = { showLogoutDialog = true },
                modifier = rowModifier,
            )

            DangerActionRow(
                title = "계정 삭제",
                icon = UntangleIcons.Trash,
                // 진행 중 탭은 흘려보낸다 — 최종 가드는 ViewModel이지만 다이얼로그 재노출이 없는 편이 자연스럽다.
                onClick = { if (!state.isDeletingAccount) showDeleteAccountDialog = true },
                modifier = rowModifier,
                enabled = !state.isDeletingAccount,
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
                textAlign = TextAlign.Center,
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
private fun appVersionCaption(): String {
    val context = LocalContext.current
    val versionName = remember(context) {
        runCatching {
            context.packageManager.getPackageInfo(context.packageName, 0).versionName
        }.getOrNull().orEmpty()
    }
    return if (versionName.isBlank()) "" else "버전 $versionName"
}
