package com.untangle.feature.chat.presentation.component

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.key
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.untangle.core.designsystem.component.UntangleBadge
import com.untangle.core.designsystem.component.UntangleCard
import com.untangle.core.designsystem.component.UntangleCheckbox
import com.untangle.core.designsystem.component.UntangleCheckboxShape
import com.untangle.core.designsystem.component.pressScaleClickable
import com.untangle.core.designsystem.icon.UntangleIcons
import com.untangle.core.designsystem.theme.UntangleTheme
import com.untangle.core.ui.component.priority
import com.untangle.feature.chat.presentation.ChatContract
import com.untangle.feature.chat.presentation.ChatMode
import com.untangle.feature.chat.presentation.HOME_CTA_LABEL
import com.untangle.feature.chat.presentation.SAVE_LABEL
import com.untangle.feature.chat.presentation.SPLIT_PICK_CTA
import com.untangle.feature.chat.presentation.SPLIT_SKIP_LABEL
import com.untangle.feature.chat.presentation.minutesText
import com.untangle.feature.chat.presentation.pickLimitNotice
import com.untangle.feature.chat.presentation.startLabel

@Composable
internal fun ConfirmationList(
    state: ChatContract.State,
    onIntent: (ChatContract.Intent) -> Unit,
) {
    AiAttachmentRow {
        when (state.mode) {
            ChatMode.QuickAdd -> QuickAddResultCard(state, onIntent)
            ChatMode.BrainDump -> BrainDumpResultCard(state, onIntent)
            ChatMode.Split -> SplitStepsResultCard(state, onIntent)
            else -> Unit
        }
    }
}

@Composable
private fun ResultCard(content: @Composable ColumnScope.() -> Unit) {
    UntangleCard(
        modifier = Modifier.fillMaxWidth(),
        shape = UntangleTheme.shapes.sm,
        contentPadding = PaddingValues(16.dp),
    ) {
        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(20.dp),
            content = content,
        )
    }
}

/** memo는 카드에 표시되지 않은 채 draft로 저장만 된다. */
@Composable
private fun QuickAddResultCard(
    state: ChatContract.State,
    onIntent: (ChatContract.Intent) -> Unit,
) {
    val colors = UntangleTheme.colors
    val card = state.visibleCards.firstOrNull() ?: return
    val draft = state.effectiveDraft(card)
    val readOnly = state.committed
    ResultCard {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.Top,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(
                    text = draft.title.ifBlank { "새 할 일" },
                    style = UntangleTheme.typography.subtitle1,
                    color = colors.label.strong,
                    modifier = Modifier.weight(1f),
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                if (!readOnly) {
                    Icon(
                        imageVector = UntangleIcons.Pen,
                        contentDescription = "수정",
                        tint = colors.label.assistive,
                        modifier = Modifier
                            .size(20.dp)
                            .pressScaleClickable(onClick = { onIntent(ChatContract.Intent.OpenCardDetail(card.id)) }),
                    )
                }
            }
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                UntangleBadge(
                    text = draft.importance.label,
                    leadingIcon = UntangleIcons.Flag,
                    backgroundColor = colors.priority(draft.importance).light,
                    contentColor = colors.priority(draft.importance).strong,
                )
                minutesText(draft.minutes)?.let { time ->
                    Text(text = "•", style = UntangleTheme.typography.caption1, color = colors.label.assistive)
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(3.dp),
                    ) {
                        Icon(
                            imageVector = UntangleIcons.Time,
                            contentDescription = null,
                            tint = colors.label.neutral,
                            modifier = Modifier.size(14.dp),
                        )
                        Text(text = time, style = UntangleTheme.typography.caption1, color = colors.label.neutral)
                    }
                }
            }
        }
        if (!readOnly) {
            CtaSection(
                saveText = "저장하기",
                retryText = "다시 작성하기",
                saveEnabled = true,
                onSave = { onIntent(ChatContract.Intent.Commit) },
                onRetry = { onIntent(ChatContract.Intent.Regenerate) },
            )
        }
    }
}

@Composable
private fun BrainDumpResultCard(
    state: ChatContract.State,
    onIntent: (ChatContract.Intent) -> Unit,
) {
    val readOnly = state.committed
    ResultCard {
        Column {
            state.visibleCards.forEachIndexed { index, card ->
                key(card.id) {
                    if (index > 0) FieldDivider()
                    val draft = state.effectiveDraft(card)
                    BrainDumpRow(
                        title = draft.title,
                        minutes = draft.minutes,
                        checked = state.isChecked(card.id),
                        readOnly = readOnly,
                        onToggle = { onIntent(ChatContract.Intent.ToggleCard(card.id)) },
                        onEdit = { onIntent(ChatContract.Intent.OpenCardDetail(card.id)) },
                    )
                }
            }
        }
        // 상한 0은 저장 CTA가 처음부터 비활성이라, 체크를 시도하기 전에도 이유가 보여야 한다.
        if (!readOnly && (state.pickLimitHit || state.pickLimit <= 0)) {
            Text(
                text = pickLimitNotice(state.pickLimit),
                style = UntangleTheme.typography.caption2,
                color = UntangleTheme.colors.label.neutral,
            )
        }
        if (!readOnly) {
            CtaSection(
                saveText = startLabel(state.commitCount),
                retryText = "다시 정리하기",
                saveEnabled = state.canStartPick,
                onSave = { onIntent(ChatContract.Intent.Commit) },
                onRetry = { onIntent(ChatContract.Intent.Regenerate) },
            )
        }
    }
}

@Composable
private fun BrainDumpRow(
    title: String,
    minutes: Int?,
    checked: Boolean,
    readOnly: Boolean,
    onToggle: () -> Unit,
    onEdit: () -> Unit,
) {
    val colors = UntangleTheme.colors
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(UntangleTheme.dimens.space3),
    ) {
        UntangleCheckbox(
            checked = checked,
            onToggle = { if (!readOnly) onToggle() },
            size = 24.dp,
            shape = UntangleCheckboxShape.Box,
        )
        Text(
            text = title,
            style = UntangleTheme.typography.body1,
            color = colors.label.strong,
            modifier = Modifier.weight(1f),
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
        minutesText(minutes)?.let {
            Text(text = it, style = UntangleTheme.typography.body3, color = colors.label.neutral)
        }
        if (!readOnly) RowEditButton(onEdit)
    }
}

/** 체크박스가 없다 — 전 단계가 순서대로 하위작업으로 저장된다. */
@Composable
private fun SplitStepsResultCard(
    state: ChatContract.State,
    onIntent: (ChatContract.Intent) -> Unit,
) {
    val readOnly = state.committed
    ResultCard {
        Column {
            state.splitTarget?.let { target ->
                Text(
                    text = target,
                    style = UntangleTheme.typography.subtitle1,
                    color = UntangleTheme.colors.label.strong,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(bottom = 8.dp),
                )
                FieldDivider()
            }
            state.visibleCards.forEachIndexed { index, card ->
                key(card.id) {
                    if (index > 0) FieldDivider()
                    val draft = state.effectiveDraft(card)
                    SplitStepRow(
                        title = draft.title,
                        // 시간은 draft가 아니라 카드 원본에서 — Split 단계는 제목만 편집할 수 있다.
                        minutes = card.estimateMinutes,
                        readOnly = readOnly,
                        onEdit = { onIntent(ChatContract.Intent.OpenCardDetail(card.id)) },
                    )
                }
            }
        }
        if (!readOnly) {
            CtaSection(
                saveText = SAVE_LABEL,
                retryText = "더 쪼개기",
                saveEnabled = state.visibleCards.isNotEmpty(),
                onSave = { onIntent(ChatContract.Intent.Commit) },
                onRetry = { onIntent(ChatContract.Intent.Regenerate) },
            )
        }
    }
}

@Composable
private fun SplitStepRow(
    title: String,
    minutes: Int?,
    readOnly: Boolean,
    onEdit: () -> Unit,
) {
    val colors = UntangleTheme.colors
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(UntangleTheme.dimens.space3),
    ) {
        // 재정렬 어포던스만 — 실제 드래그는 아직 없다.
        Icon(
            imageVector = UntangleIcons.Handle,
            contentDescription = null,
            tint = colors.label.assistive,
            modifier = Modifier.size(20.dp),
        )
        Text(
            text = title,
            style = UntangleTheme.typography.body1,
            color = colors.label.strong,
            modifier = Modifier.weight(1f),
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
        minutesText(minutes)?.let {
            Text(text = it, style = UntangleTheme.typography.body3, color = colors.label.neutral)
        }
        if (!readOnly) RowEditButton(onEdit)
    }
}

@Composable
private fun FieldDivider() {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(UntangleTheme.dimens.hairline)
            .background(UntangleTheme.colors.line.light),
    )
}

@Composable
private fun RowEditButton(onEdit: () -> Unit) {
    Icon(
        imageVector = UntangleIcons.Pen,
        contentDescription = "수정",
        tint = UntangleTheme.colors.label.alternative,
        modifier = Modifier
            .size(20.dp)
            .pressScaleClickable(onClick = onEdit),
    )
}

@Composable
private fun CtaSection(
    saveText: String,
    retryText: String,
    saveEnabled: Boolean,
    onSave: () -> Unit,
    onRetry: () -> Unit,
) {
    Column(
        modifier = Modifier.fillMaxWidth(),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        CardSaveButton(text = saveText, onClick = onSave, modifier = Modifier.fillMaxWidth(), enabled = saveEnabled)
        CardRetryButton(text = retryText, onClick = onRetry)
    }
}

/** 정본이 violet rounded 사각형이라 pill 아톰(`UntangleButton`)을 쓰지 않는다. */
@Composable
private fun CardSaveButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) {
    val colors = UntangleTheme.colors
    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .clip(UntangleTheme.shapes.sm)
            .background(if (enabled) colors.primary.normal else colors.label.disable)
            .pressScaleClickable(onClick = onClick, enabled = enabled)
            .padding(horizontal = 16.dp, vertical = 12.dp),
    ) {
        Text(text = text, style = UntangleTheme.typography.subtitle2, color = colors.staticWhite)
    }
}

@Composable
private fun CardRetryButton(text: String, onClick: () -> Unit) {
    val colors = UntangleTheme.colors
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp),
        modifier = Modifier.pressScaleClickable(onClick = onClick),
    ) {
        Icon(
            imageVector = UntangleIcons.Refresh,
            contentDescription = null,
            tint = colors.label.alternative,
            modifier = Modifier.size(16.dp),
        )
        Text(text = text, style = UntangleTheme.typography.caption2, color = colors.label.alternative)
    }
}

@Composable
internal fun WhatNowPickCard(
    state: ChatContract.State,
    onIntent: (ChatContract.Intent) -> Unit,
) {
    val colors = UntangleTheme.colors
    val pick = state.whatNowRec ?: return

    AiAttachmentRow {
        UntangleCard(
            modifier = Modifier.fillMaxWidth(),
            shape = UntangleTheme.shapes.sm,
            contentPadding = PaddingValues(16.dp),
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(
                    text = pick.taskTitle ?: "지금 하면 좋은 일",
                    style = UntangleTheme.typography.title3,
                    color = colors.label.strong,
                )
                SoftTile(label = "이유", value = pick.reason, emphasised = false)
                pick.firstStep?.let { SoftTile(label = "첫 단계", value = it, emphasised = true) }

                if (!state.committed) {
                    CtaSection(
                        saveText = "저장하기",
                        retryText = "다시 작성하기",
                        saveEnabled = true,
                        onSave = { onIntent(ChatContract.Intent.Commit) },
                        onRetry = { onIntent(ChatContract.Intent.Regenerate) },
                    )
                }
            }
        }
    }
}

/**
 * [아직 없어] 스킵이 `committed`일 때만인 이유 — 진입하자마자 뜨는 카드는 그 자체가 플로우의 본
 * 작업이라 건너뛸 대상이 아니고, 온보딩은 어느 경우에도 한 번의 쪼개기를 요구한다.
 */
@Composable
internal fun SplitPickCard(
    state: ChatContract.State,
    onIntent: (ChatContract.Intent) -> Unit,
) {
    val colors = UntangleTheme.colors
    AiAttachmentRow {
        ResultCard {
            Column {
                state.pickTargets.forEachIndexed { index, task ->
                    key(task.id) {
                        if (index > 0) FieldDivider()
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(UntangleTheme.dimens.space3),
                        ) {
                            UntangleCheckbox(
                                checked = task.id == state.splitPickId,
                                onToggle = { onIntent(ChatContract.Intent.ToggleSplitPick(task.id)) },
                                size = 24.dp,
                                shape = UntangleCheckboxShape.Box,
                            )
                            Text(
                                text = task.title,
                                style = UntangleTheme.typography.body1,
                                color = colors.label.strong,
                                modifier = Modifier.weight(1f),
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                            )
                            minutesText(task.estimatedMinutes)?.let {
                                Text(text = it, style = UntangleTheme.typography.body3, color = colors.label.neutral)
                            }
                        }
                    }
                }
            }
            Column(
                modifier = Modifier.fillMaxWidth(),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                CardSaveButton(
                    text = SPLIT_PICK_CTA,
                    onClick = { onIntent(ChatContract.Intent.ConfirmSplitPick) },
                    modifier = Modifier.fillMaxWidth(),
                    enabled = state.splitPickId != null,
                )
                // 스킵은 BD 저장 직후 턴에만. 온보딩에서 이 카드가 뜨는 경로는 정원 폴백뿐이고
                // 그 재구성은 committed=false라 이미 숨지만, 그 불변식이 리듀서 배치에 달려 있어
                // 온보딩 가드를 남긴다.
                if (!state.onboarding && state.committed) {
                    Text(
                        text = SPLIT_SKIP_LABEL,
                        style = UntangleTheme.typography.caption2,
                        color = colors.label.alternative,
                        modifier = Modifier.pressScaleClickable(
                            onClick = { onIntent(ChatContract.Intent.DeclineSplit) },
                        ),
                    )
                }
            }
        }
    }
}

@Composable
internal fun HomeCtaButton(onIntent: (ChatContract.Intent) -> Unit) {
    AiAttachmentRow {
        CardSaveButton(
            text = HOME_CTA_LABEL,
            onClick = { onIntent(ChatContract.Intent.GoHome) },
            modifier = Modifier.fillMaxWidth(),
        )
    }
}

@Composable
private fun SoftTile(label: String, value: String, emphasised: Boolean) {
    val colors = UntangleTheme.colors
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(UntangleTheme.shapes.md)
            .background(if (emphasised) colors.primary.lighter else colors.background.gray)
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        Text(
            text = label,
            style = UntangleTheme.typography.caption2,
            color = if (emphasised) colors.primary.dark else colors.label.neutral,
            fontWeight = FontWeight.Bold,
        )
        Text(
            text = value,
            style = UntangleTheme.typography.body3,
            color = if (emphasised) colors.primary.dark else colors.label.strong,
            fontWeight = if (emphasised) FontWeight.Bold else FontWeight.Normal,
        )
    }
}
