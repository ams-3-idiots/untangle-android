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
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import com.untangle.core.common.legal.LegalLinks
import com.untangle.core.designsystem.component.UntangleDialog
import com.untangle.core.designsystem.icon.UntangleIcons
import com.untangle.core.designsystem.theme.UntangleTheme
import com.untangle.core.ui.component.UntangleReportSheet
import com.untangle.core.ui.component.UntangleScreenHeader
import com.untangle.feature.settings.R
import com.untangle.feature.settings.presentation.component.DangerActionRow
import com.untangle.feature.settings.presentation.component.ExternalLinkRow
import com.untangle.feature.settings.presentation.component.SettingsNavRow

/**
 * Report modal labels — **index-aligned** with `ReportType` declaration order(`entries[index]` 해석).
 * 리스트 조립이 코드에 남아야 그 순서 계약이 보인다(string-array로 옮기면 xml에 숨는다).
 */
@Composable
private fun feedbackTypeOptions(): List<String> = listOf(
    stringResource(R.string.settings_feedback_type_inaccurate),           // INACCURATE
    stringResource(R.string.settings_feedback_type_incomplete_response),  // INCOMPLETE_RESPONSE
    stringResource(R.string.settings_feedback_type_content_report),       // CONTENT_REPORT
    stringResource(R.string.settings_feedback_type_other),                // OTHER
)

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
                title = stringResource(R.string.settings_title),
                onBack = { onIntent(SettingsContract.Intent.Back) },
                // 삭제 in-flight 중 이탈은 `DELETE me` 왕복을 자른다 — 서버가 이미 처리했으면
                // 기기에만 데이터가 남는다(최종 가드는 ViewModel).
                enabled = !state.isDeletingAccount,
            )

            SettingsNavRow(
                title = stringResource(R.string.settings_row_feedback),
                icon = Icons.Outlined.Feedback,
                onClick = { onIntent(SettingsContract.Intent.OpenReportSheet) },
                modifier = rowModifier,
            )

            ExternalLinkRow(
                title = stringResource(R.string.settings_row_contact),
                icon = UntangleIcons.Message,
                url = LegalLinks.CONTACT_URL,
                modifier = rowModifier,
            )

            ExternalLinkRow(
                title = stringResource(R.string.settings_row_terms),
                icon = Icons.Outlined.Description,
                url = LegalLinks.TERMS_OF_SERVICE_URL,
                modifier = rowModifier,
            )

            SettingsNavRow(
                title = stringResource(R.string.settings_row_privacy),
                icon = Icons.Outlined.PrivacyTip,
                onClick = { onIntent(SettingsContract.Intent.OpenPrivacy) },
                modifier = rowModifier,
            )

            DangerActionRow(
                title = stringResource(R.string.settings_row_logout),
                icon = Icons.AutoMirrored.Filled.Logout,
                onClick = { showLogoutDialog = true },
                modifier = rowModifier,
            )

            DangerActionRow(
                title = stringResource(R.string.settings_row_delete_account),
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
            title = stringResource(R.string.settings_row_feedback),
            typeOptions = feedbackTypeOptions(),
            notice = stringResource(R.string.settings_report_notice),
            onSubmit = { typeIndex, detailText ->
                onIntent(SettingsContract.Intent.SubmitFeedback(typeIndex, detailText))
            },
            onDismissRequest = { onIntent(SettingsContract.Intent.CloseReportSheet) },
        )
    }

    if (showLogoutDialog) {
        UntangleDialog(
            title = stringResource(R.string.settings_logout_dialog_title),
            text = stringResource(R.string.settings_logout_dialog_body),
            confirmLabel = stringResource(R.string.settings_row_logout),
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
            title = stringResource(R.string.settings_delete_account_dialog_title),
            text = stringResource(R.string.settings_delete_account_dialog_body),
            confirmLabel = stringResource(R.string.settings_row_delete_account),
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
    return if (versionName.isBlank()) "" else stringResource(R.string.settings_version_caption, versionName)
}
