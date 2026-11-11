package com.untangle.feature.settings.presentation

import androidx.compose.foundation.background
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.Feedback
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.vectorResource
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import com.untangle.core.designsystem.component.UntangleDialog
import com.untangle.core.designsystem.icon.UntangleIcons
import com.untangle.core.designsystem.theme.UntangleTheme
import com.untangle.core.ui.component.UntangleReportSheet
import com.untangle.core.ui.component.UntangleScreenHeader
import com.untangle.feature.settings.R
import com.untangle.feature.settings.presentation.component.DangerActionRow
import com.untangle.feature.settings.presentation.component.ExternalLinkRow
import com.untangle.feature.settings.presentation.component.SettingsGroup
import com.untangle.feature.settings.presentation.component.SettingsNavRow
import com.untangle.feature.settings.presentation.component.SettingsToggleRow

@Composable
private fun feedbackTypeOptions(): List<String> = listOf(
    stringResource(R.string.settings_feedback_type_inaccurate),           // INACCURATE
    stringResource(R.string.settings_feedback_type_incomplete_response),  // INCOMPLETE_RESPONSE
    stringResource(R.string.settings_feedback_type_content_report),       // CONTENT_REPORT
    stringResource(R.string.settings_feedback_type_other),                // OTHER
)

/**
 * 이용약관이 여기 남는 이유는 **로그인한 사용자도 앱 안에서** 약관에 닿아야 하기 때문이다
 * (Apple 5.1.1(i) — 로그인 화면 고지는 로그인 전에만 보인다). 처리방침은 같은 이유로 앱 안에
 * 있되 "개인정보 처리" 화면에 있다 — 거부 스위치와 한 화면이어야 §5·§7의 약속이 읽은 자리에서 닿는다.
 */
@Composable
internal fun SettingsScreen(
    state: SettingsContract.State,
    onIntent: (SettingsContract.Intent) -> Unit,
    isOnline: () -> Boolean,
    modifier: Modifier = Modifier,
) {
    val colors = UntangleTheme.colors
    val dimens = UntangleTheme.dimens
    val typography = UntangleTheme.typography

    var showDeleteAccountDialog by remember { mutableStateOf(false) }

    val groupModifier = Modifier.padding(horizontal = dimens.gutter)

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
                // 기기에만 데이터가 남는다.
                enabled = !state.isDeletingAccount,
            )

            // 가로 모드·작은 화면에서도 아래 행에 닿도록 목록만 스크롤한다.
            Column(
                modifier = Modifier
                    .weight(1f)
                    .verticalScroll(rememberScrollState())
                    .padding(top = dimens.space3),
                verticalArrangement = Arrangement.spacedBy(dimens.space4),
            ) {
                val linkedCalendar = state.linkedCalendar
                SettingsToggleRow(
                    title = stringResource(R.string.settings_row_calendar_link),
                    icon = UntangleIcons.Calendar,
                    checked = linkedCalendar != null,
                    onCheckedChange = { onIntent(SettingsContract.Intent.CalendarLinkToggled(it, isOnline())) },
                    modifier = groupModifier,
                    body = linkedCalendar?.let {
                        it.displayName?.let { name ->
                            stringResource(R.string.settings_calendar_link_body, it.accountName, name)
                        } ?: it.accountName
                    },
                    // 켜진 채 항목을 누르면 연결한 캘린더를 바꾼다.
                    onClick = {
                        if (linkedCalendar == null) {
                            onIntent(SettingsContract.Intent.CalendarLinkToggled(checked = true, isOnline = isOnline()))
                        } else {
                            onIntent(SettingsContract.Intent.ChangeCalendar)
                        }
                    },
                )

                SettingsGroup(
                    modifier = groupModifier,
                    rows = listOf(
                        {
                            SettingsNavRow(
                                title = stringResource(R.string.settings_row_notification),
                                icon = UntangleIcons.Alarm,
                                onClick = { onIntent(SettingsContract.Intent.NavigateToNotificationSettings) },
                            )
                        },
                    ),
                )

                SettingsGroup(
                    modifier = groupModifier,
                    rows = listOf(
                        {
                            SettingsNavRow(
                                title = stringResource(R.string.settings_row_feedback),
                                icon = Icons.Filled.Feedback,
                                onClick = { onIntent(SettingsContract.Intent.OpenReportSheet) },
                            )
                        },
                        {
                            ExternalLinkRow(
                                title = stringResource(R.string.settings_row_contact),
                                icon = ImageVector.vectorResource(R.drawable.ic_settings_chat_bubble),
                                url = LegalLinks.CONTACT_URL,
                                onClick = { onIntent(SettingsContract.Intent.ContactTapped) },
                            )
                        },
                        {
                            ExternalLinkRow(
                                title = stringResource(R.string.settings_row_rate_app),
                                icon = ImageVector.vectorResource(R.drawable.ic_settings_star),
                                url = LegalLinks.PLAY_STORE_REVIEW_URL,
                            )
                        },
                    ),
                )

                SettingsGroup(
                    modifier = groupModifier,
                    rows = listOf(
                        {
                            ExternalLinkRow(
                                title = stringResource(R.string.settings_row_terms),
                                icon = Icons.Filled.Description,
                                url = LegalLinks.TERMS_OF_SERVICE_URL,
                            )
                        },
                        {
                            SettingsNavRow(
                                title = stringResource(R.string.settings_row_privacy),
                                icon = UntangleIcons.Shield,
                                onClick = { onIntent(SettingsContract.Intent.NavigateToPrivacy) },
                            )
                        },
                    ),
                )

                SettingsGroup(
                    modifier = groupModifier,
                    rows = listOf(
                        {
                            DangerActionRow(
                                title = stringResource(R.string.settings_row_delete_account),
                                icon = UntangleIcons.Trash,
                                onClick = { if (!state.isDeletingAccount) showDeleteAccountDialog = true },
                                enabled = !state.isDeletingAccount,
                            )
                        },
                    ),
                )
            }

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
