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

/* --------------------------------------------------------------------------------------
 * Result cards for the Chat overlay (presentation/component) — the single card the design nests
 * under the AI turn for each mode: QuickAdd card (Figma 127:7487), BrainDump rows (127:6124),
 * Split steps (196:22139), plus the Split target picker (196:20213) and the WhatNow pick (§7).
 * Dispatched from ChatMessageItem; the card is read-only once [ChatContract.State.committed] (the
 * flow continues in-conversation after 저장, so the card stays in scrollback without a second save).
 * Result rows edit via a corner 연필 only — the design has no per-row 삭제 (#117 §2).
 * ------------------------------------------------------------------------------------ */

/* ===== Result confirmation card (BD / QuickAdd / Split steps) ===== */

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

/** The white result-card surface (Figma Chat/Basic result card — radius 10 (`shapes.sm`), pad 16). */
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

/**
 * QuickAdd compact single card (Figma 127:7487, #5a): the task title with a corner 연필, then a meta
 * row [⚑ 중요도 배지 · • · 🕐 예상 시간], then [저장하기] / [다시 작성하기]. The 연필 opens the shared edit
 * sheet ([ChatCardDetailSheet]) where title/memo/importance/estimate are edited; the card reflects
 * the committed draft (memo is not shown on the card — it is saved via the draft on 담기).
 */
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

/**
 * BrainDump result card (신 정본 Figma 413:11443, #131): a row per candidate (네모 체크 + 제목 + 시간 +
 * 연필 수정), then [{n}가지 저장하기] / [다시 정리하기]. Checks are **opt-in picks** (default unchecked,
 * 최대 [ChatContract.State.pickLimit]개 — [ChatContract.State.canStartPick] gates the CTA); trying one
 * pick past the limit shows the in-card caption ([pickLimitNotice], no snackbar) — the limit is
 * per-flow (#148), so the copy is built from the current limit rather than a fixed constant. Rows
 * edit only (no 삭제 — #117 §2).
 */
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
        // 선택 상한 안내 (#131 · 상한 파라미터화 #148) — 카드 내 캡션(스낵바 금지); 성공 토글/새 턴에
        // 리듀서가 지운다.
        if (!readOnly && state.pickLimitHit) {
            Text(
                text = pickLimitNotice(state.pickLimit),
                style = UntangleTheme.typography.caption2,
                color = UntangleTheme.colors.label.neutral,
            )
        }
        if (!readOnly) {
            CtaSection(
                // 라벨에 선택 개수가 들어간다("3가지 저장하기") — 0개(비활성)면 개수 없이 폴백.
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

/**
 * Split step result card (Figma 196:22139): the **쪼갠 대상 제목** header, then a row per step (드래그
 * 핸들 + 제목 + 연필 수정), then [저장하기] / [더 쪼개기]. Steps have no checkbox — all steps are saved as
 * ordered subtasks; the handle is decorative (visual reorder affordance only). The 연필 opens
 * [ChatStepEditSheet].
 *
 * 대상 제목은 [ChatContract.State.splitTarget] — "무엇을 쪼갠 결과인지"가 카드만 봐도 드러나야 한다
 * (#148, 사용자 제공 디자인: [제목] → [구분선] → [단계 행들]). 아직 타깃이 없는 턴(질문 단계 등)이면
 * 헤더는 생략한다.
 */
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
                        // 시간은 **카드 원본**에서 읽는다 (#157): Split 단계는 제목만 편집할 수 있어
                        // (`ChatStepEditSheet`) draft의 minutes는 시드값 그대로이고, 편집 대상이 아닌
                        // 값을 draft 경유로 읽으면 "어디가 정본인지"가 흐려진다.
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

/**
 * One Split step row. 예상 시간은 [BrainDumpRow]와 **같은 형상**으로 제목 뒤에 붙는다 (#157 D4) —
 * AI가 단계마다 채워 보내고 저장까지 되는 값인데 카드에서만 보이지 않아 흐름이 두 번 끊겨 있었다.
 */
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
        // Drag handle — visual reorder affordance only (no actual drag in the mock).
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

/* ===== Shared card controls ===== */

/** Full-width hairline between fields/rows inside a result card (`line.light`). */
@Composable
private fun FieldDivider() {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(UntangleTheme.dimens.hairline)
            .background(UntangleTheme.colors.line.light),
    )
}

/** The corner 연필 that opens a row/card's edit sheet (§0.4 수정 — result rows edit only, #117 §2). */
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

/** The in-card CTA: a primary [저장하기 / 이 할 일 …] button over a quiet ↻ retry text button. */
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

/** In-card primary save button (Figma: violet rounded-10 rectangle, not the pill atom). */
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

/** In-card quiet retry (↻ + grey caption): 다시 작성하기 / 다시 정리하기 / 더 쪼개기. */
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

/* ===== WhatNow (§7 · §8c) — one pick + reason + 저장 / 다시 작성하기 ===== */

/**
 * WhatNow pick card (§8c): the single recommendation + 이유 + 첫 단계, then the standard [저장하기] /
 * [다시 작성하기] CTA (no "지금 이거 하나" badge, no 수락/다른 제안 — #117 §8). 저장 commits the pick as a
 * top-level todo like the other modes; the CTA hides once committed (the flow continues below).
 */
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

/* ===== Split pick (#131) — 저장 직후 "이 중에 더 작게 나눠보고 싶은 일이 있나요?" 선택 카드 ===== */

/**
 * Split-pick card ([ChatMessage.SplitPick] renderer, 신 정본 Figma 413:11585 · #131): the candidate
 * todos ([ChatContract.State.pickTargets]) as **single-select** Box-check rows (제목 + "n분"), then
 * [세분화하기] (enabled only with a selection). Confirming mounts the pick as the Split context
 * target (no re-add: the task is already in Room).
 *
 * The quiet [아직 없어] skip shows **only outside onboarding and only after a save**
 * (`!onboarding && committed`, #148): 저장 직후의 "이 중에 더 나눠볼까요?" 턴은 건너뛸 수 있어야 하지만,
 * 진입하자마자 뜨는 쪼개기 선택 카드에는 스킵이 없다(그 카드가 곧 그 플로우의 본 작업이라 건너뛸
 * 대상이 아니다). 온보딩은 어느 경우에도 한 번의 쪼개기를 요구한다.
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
                // 스킵은 "저장 직후" 턴에서만 (#148 — 진입 직후 카드엔 미노출), 온보딩은 항상 미노출.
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

/**
 * 온보딩 완주 CTA ([ChatMessage.HomeCta] renderer, #131) — the [홈으로 가기] primary button under the
 * onb_done bubble. Emits [ChatContract.Intent.GoHome] → `SideEffect.NavigateHome` → the host closes
 * the sheet (the single explicit dismiss exception, #117).
 */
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

/** A soft rounded tile with a muted label + value (WhatNow reason / first step). */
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
