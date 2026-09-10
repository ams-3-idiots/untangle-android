package com.untangle.feature.chat.presentation.component

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.untangle.core.designsystem.component.UntangleBadge
import com.untangle.core.designsystem.component.UntangleCard
import com.untangle.core.designsystem.component.UntangleCheckbox
import com.untangle.core.designsystem.component.UntangleCheckboxShape
import com.untangle.core.designsystem.component.pressScaleClickable
import com.untangle.core.designsystem.icon.UntangleIcons
import com.untangle.core.designsystem.theme.UntangleTheme
import com.untangle.core.ui.component.estimateLabel
import com.untangle.feature.chat.R
import com.untangle.feature.chat.presentation.CardSubtask
import com.untangle.feature.chat.presentation.ChatContract
import com.untangle.feature.chat.presentation.ChatMessage
import com.untangle.feature.chat.presentation.ChatMode

/* --------------------------------------------------------------------------------------
 * Result cards nested under the AI turn per mode: QuickAdd (Figma 127:7487) · BrainDump (127:6124) ·
 * Split steps (196:22139) · Split pick (196:20213) · WhatNow. Read-only once committed — 저장 후
 * 대화가 지속되어 카드는 스크롤백에 남는다; rows edit via 연필 only(디자인에 per-row 삭제 없음).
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

/** The white result-card surface (Figma Chat/Basic result card). */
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

/** QuickAdd 단일 카드 (Figma 127:7487). memo는 카드에 표시되지 않은 채 draft로 저장만 된다. */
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
                    text = draft.title.ifBlank { stringResource(R.string.chat_quick_add_untitled) },
                    style = UntangleTheme.typography.subtitle1,
                    color = colors.label.strong,
                    modifier = Modifier.weight(1f),
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                if (!readOnly) {
                    Icon(
                        imageVector = UntangleIcons.Pen,
                        contentDescription = stringResource(R.string.chat_card_cd_edit),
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
                    text = stringResource(draft.importance.labelRes),
                    leadingIcon = UntangleIcons.Flag,
                    backgroundColor = colors.priority(draft.importance).light,
                    contentColor = colors.priority(draft.importance).strong,
                )
                draft.minutes?.let { minutes ->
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
                        // 형제 배지가 넓어져도 시간이 접히지 않게(줄바꿈 = 사라져 보인다).
                        Text(
                            text = estimateLabel(minutes),
                            style = UntangleTheme.typography.caption1,
                            color = colors.label.neutral,
                            maxLines = 1,
                            softWrap = false,
                        )
                    }
                }
            }
        }
        if (!readOnly) {
            CtaSection(
                saveText = stringResource(R.string.chat_cta_save),
                retryText = stringResource(R.string.chat_cta_rewrite),
                saveEnabled = true,
                onSave = { onIntent(ChatContract.Intent.Commit) },
                onRetry = { onIntent(ChatContract.Intent.Regenerate) },
            )
        }
    }
}

/** BrainDump result card (Figma 413:11443) — 전부 체크된 채 도착하고 사용자가 빼는 쪽으로 고른다. */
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
        if (!readOnly) {
            CtaSection(
                // 라벨에 선택 개수가 들어간다("3가지 저장하기") — 0개(비활성)면 개수 없이 폴백.
                saveText = if (state.commitCount > 0) {
                    stringResource(R.string.chat_cta_save_count, state.commitCount)
                } else {
                    stringResource(R.string.chat_cta_save)
                },
                saveEnabled = state.canStartPick,
                onSave = { onIntent(ChatContract.Intent.Commit) },
            )
        }
    }
}

/**
 * 체크·제목·시간을 한 덩어리로 묶어 **행 어디를 눌러도 토글**한다(체크박스 24dp만 조준하게 두지
 * 않는다). 연필은 그 덩어리 **밖**의 형제라 자기 클릭과 시맨틱을 그대로 갖는다 — 클릭 영역 안에
 * 넣으면 `clickable`이 자손 시맨틱을 병합해 수정 액션이 스크린리더에서 사라진다.
 */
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
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(UntangleTheme.dimens.space3),
    ) {
        Row(
            modifier = Modifier
                .weight(1f)
                .rowToggleClickable(enabled = !readOnly, onClick = onToggle)
                .heightIn(min = RowMinTouchTarget)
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
            RowMinutesLabel(minutes)
        }
        if (!readOnly) RowEditButton(onEdit)
    }
}

/**
 * Split step card (Figma 196:22139) — 체크박스 없음(전 단계가 순서대로 하위작업 저장); 헤더의 쪼갠
 * 대상 제목은 "무엇을 쪼갠 결과인지"를 카드만 봐도 드러내기 위한 것, 타깃 없는 턴이면 생략.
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
                        // 시간은 **카드 원본**에서 읽는다: Split 단계는 제목만 편집할 수 있어 draft의
                        // minutes는 시드값 그대로 — 편집 대상이 아닌 값을 draft 경유로 읽으면 정본이 흐려진다.
                        minutes = card.estimateMinutes,
                        readOnly = readOnly,
                        onEdit = { onIntent(ChatContract.Intent.OpenCardDetail(card.id)) },
                    )
                }
            }
        }
        if (!readOnly) {
            CtaSection(
                saveText = stringResource(R.string.chat_cta_save),
                retryText = stringResource(R.string.chat_cta_split_more),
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
        RowMinutesLabel(minutes)
        if (!readOnly) RowEditButton(onEdit)
    }
}

/* ===== 09/09 개정 카드 2종 — dumped 담기 카드 · splited 하위 단계 카드 ===== */

/**
 * dumped 턴이 새로 만든 항목 카드(Figma T1~T3) — 저장 전까지 기기에 없다. 저장하면 잠기고
 * 체크 토글도 함께 닫힌다: 이미 반영된 목록을 카드에서 다시 고르게 두면 무엇이 저장됐는지가
 * 스크롤백에서 사라진다.
 */
@Composable
internal fun DumpCardView(
    card: ChatMessage.DumpCard,
    onToggle: (String) -> Unit,
    onSave: () -> Unit,
) {
    val colors = UntangleTheme.colors
    val checkedCount = card.items.count { it.id in card.checked }
    UntangleCard(
        modifier = Modifier.fillMaxWidth(),
        shape = UntangleTheme.shapes.sm,
        contentPadding = PaddingValues(16.dp),
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(UntangleTheme.dimens.space1)) {
            card.items.forEach { item ->
                key(item.id) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .rowToggleClickable(enabled = !card.saved, onClick = { onToggle(item.id) })
                            .heightIn(min = RowMinTouchTarget)
                            .padding(vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        UntangleCheckbox(
                            checked = item.id in card.checked,
                            onToggle = { if (!card.saved) onToggle(item.id) },
                            size = 22.dp,
                            shape = UntangleCheckboxShape.Box,
                        )
                        Text(
                            text = item.title,
                            style = UntangleTheme.typography.body1,
                            color = colors.label.normal,
                            modifier = Modifier.weight(1f),
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                        item.estimatedMinutes?.let { minutes ->
                            Text(
                                text = estimateLabel(minutes),
                                style = UntangleTheme.typography.body3,
                                color = colors.label.neutral,
                                maxLines = 1,
                                softWrap = false,
                            )
                        }
                    }
                }
            }
        }
        CardSaveButton(
            text = when {
                card.saved -> stringResource(R.string.chat_dump_card_saved)
                checkedCount > 0 -> stringResource(R.string.chat_cta_save_count, checkedCount)
                else -> stringResource(R.string.chat_dump_card_save_empty)
            },
            onClick = onSave,
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = UntangleTheme.dimens.space2),
            enabled = !card.saved && checkedCount > 0,
        )
    }
}

/**
 * splited 턴의 부모 카드(Figma T4~T6) — 하위 단계는 이미 기기에 반영돼 있어 저장 CTA가 없다.
 * 행을 탭하면 그 자리가 입력 필드가 되고, 포커스를 놓거나 완료를 누르면 이름만 로컬에서 바뀐다.
 *
 * @param editingSubtaskId 편집 중인 행. 입력바를 걷을지 판단하는 화면이 같은 값을 읽어야 해
 *   카드가 아니라 화면이 든다.
 */
@Composable
internal fun SplitCardView(
    card: ChatMessage.SplitCard,
    editingSubtaskId: String?,
    onStartEdit: (String?) -> Unit,
    onRegenerate: () -> Unit,
    onEditSubtask: (String, String) -> Unit,
) {
    val colors = UntangleTheme.colors
    UntangleCard(
        modifier = Modifier.fillMaxWidth(),
        shape = UntangleTheme.shapes.sm,
        contentPadding = PaddingValues(16.dp),
    ) {
        Text(
            text = card.parentTitle,
            style = UntangleTheme.typography.subtitle1,
            color = colors.label.normal,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier
                .fillMaxWidth()
                .padding(bottom = UntangleTheme.dimens.space3),
        )
        FieldDivider()
        Column(
            verticalArrangement = Arrangement.spacedBy(UntangleTheme.dimens.space1),
            modifier = Modifier.padding(top = UntangleTheme.dimens.space3),
        ) {
            card.subtasks.forEach { subtask ->
                key(subtask.id) {
                    SubtaskRow(
                        subtask = subtask,
                        editing = editingSubtaskId == subtask.id,
                        onStartEdit = { onStartEdit(subtask.id) },
                        onCommit = { title ->
                            onStartEdit(null)
                            onEditSubtask(subtask.id, title)
                        },
                    )
                }
            }
        }
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = UntangleTheme.dimens.space3),
            horizontalArrangement = Arrangement.Center,
        ) {
            CardRetryButton(text = stringResource(R.string.chat_cta_split_more), onClick = onRegenerate)
        }
    }
}

@Composable
private fun SubtaskRow(
    subtask: CardSubtask,
    editing: Boolean,
    onStartEdit: () -> Unit,
    onCommit: (String) -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = RowMinTouchTarget)
            .padding(vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(UntangleTheme.dimens.space3),
    ) {
        Box(
            modifier = Modifier.size(20.dp),
            contentAlignment = Alignment.Center,
        ) {
            Box(
                modifier = Modifier
                    .size(4.dp)
                    .clip(CircleShape)
                    .background(UntangleTheme.colors.label.alternative),
            )
        }
        if (editing) {
            SubtaskEditor(initial = subtask.title, onCommit = onCommit, modifier = Modifier.weight(1f))
        } else {
            Text(
                text = subtask.title,
                style = UntangleTheme.typography.body3,
                color = UntangleTheme.colors.label.normal,
                modifier = Modifier
                    .weight(1f)
                    .rowEditClickable(onClick = onStartEdit),
            )
        }
    }
}

/**
 * 인라인 이름 편집. 빈 값은 되돌린다 — 지우기가 아니라 오타 수정 자리이고, 이름 없는 단계는
 * 홈에서 식별할 수 없다(빈 값을 흘리면 `EditSubtask` 핸들러가 무시해 원래 제목이 남는다).
 */
@Composable
private fun SubtaskEditor(
    initial: String,
    onCommit: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = UntangleTheme.colors
    // 커서는 글자 끝에 선다 — 이 자리는 오타를 고치는 곳이라 처음부터 다시 쓰게 만들 이유가 없다.
    var value by remember(initial) {
        mutableStateOf(TextFieldValue(initial, TextRange(initial.length)))
    }
    var focused by remember { mutableStateOf(false) }
    val focusRequester = remember { FocusRequester() }
    val focusManager = LocalFocusManager.current
    LaunchedEffect(Unit) { focusRequester.requestFocus() }
    BasicTextField(
        value = value,
        // 표시 행처럼 접힌다 — 한 줄로 두면 긴 제목이 옆으로 밀려 편집 중에만 보이는 폭이 달라진다.
        // 개행은 제목의 값이 아니라 IME Done으로 흡수하고, 붙여넣기로 들어온 것은 커밋 때 공백으로 접는다.
        onValueChange = { value = it },
        singleLine = false,
        maxLines = 3,
        textStyle = UntangleTheme.typography.body3.copy(color = colors.label.normal),
        cursorBrush = SolidColor(colors.primary.normal),
        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
        keyboardActions = KeyboardActions(onDone = { focusManager.clearFocus() }),
        modifier = modifier
            .border(UntangleTheme.dimens.hairline, colors.primary.normal, UntangleTheme.shapes.sm)
            .padding(horizontal = 10.dp, vertical = 6.dp)
            .focusRequester(focusRequester)
            // 포커스를 한 번도 못 받은 첫 프레임의 false는 편집 시작이 아니라 초기값이다.
            .onFocusChanged { state ->
                if (state.isFocused) {
                    focused = true
                } else if (focused) {
                    onCommit(value.text.replace(Regex("\\s*\\n\\s*"), " ").trim())
                }
            },
    )
}

/** 행 전체 = 편집 진입. `pressScale`은 raw pointerInput이라 TalkBack이 활성화할 수 없다. */
@Composable
private fun Modifier.rowEditClickable(onClick: () -> Unit): Modifier {
    val interaction = remember { MutableInteractionSource() }
    return clickable(
        interactionSource = interaction,
        indication = null,
        role = Role.Button,
        onClick = onClick,
    )
}

/* ===== Shared card controls ===== */

/** 탭 가능한 카드 행의 최소 높이 — 체크 24 + 세로 패딩 12 = 36dp라 손끝 크기에 못 미친다. */
private val RowMinTouchTarget = 44.dp

/**
 * 행 전체 = 토글. `pressScale`은 raw pointerInput이라 TalkBack이 활성화할 수 없어 쓰지 않는다
 * (클릭 시맨틱이 붙는 `clickable`). ripple 대신 무표시 — 상태 변화는 체크 글리프가 말한다.
 */
@Composable
private fun Modifier.rowToggleClickable(enabled: Boolean = true, onClick: () -> Unit): Modifier {
    val interaction = remember { MutableInteractionSource() }
    return clickable(
        interactionSource = interaction,
        indication = null,
        enabled = enabled,
        role = Role.Checkbox,
        onClick = onClick,
    )
}

/**
 * 행 우측 시간 라벨. **접히거나 잘리지 않는다**(`maxLines = 1` + `softWrap = false`) — "1시간 30분"
 * 처럼 길어진 값이 폭 경쟁에서 줄바꿈돼 사라져 보이면 안 된다. 좁아지면 양보하는 쪽은 제목이다.
 */
@Composable
private fun RowMinutesLabel(minutes: Int?) {
    if (minutes == null) return
    Text(
        text = estimateLabel(minutes),
        style = UntangleTheme.typography.body3,
        color = UntangleTheme.colors.label.neutral,
        maxLines = 1,
        softWrap = false,
    )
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
        contentDescription = stringResource(R.string.chat_card_cd_edit),
        tint = UntangleTheme.colors.label.alternative,
        modifier = Modifier
            .size(20.dp)
            .pressScaleClickable(onClick = onEdit),
    )
}

/** 저장 CTA(+ 옵션 재실행) — [retryText]·[onRetry]가 함께 주어질 때만 재실행 버튼을 단다. */
@Composable
private fun CtaSection(
    saveText: String,
    saveEnabled: Boolean,
    onSave: () -> Unit,
    retryText: String? = null,
    onRetry: (() -> Unit)? = null,
) {
    Column(
        modifier = Modifier.fillMaxWidth(),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        CardSaveButton(text = saveText, onClick = onSave, modifier = Modifier.fillMaxWidth(), enabled = saveEnabled)
        if (retryText != null && onRetry != null) CardRetryButton(text = retryText, onClick = onRetry)
    }
}

/**
 * In-card primary save button — Figma는 violet rounded-10 사각형이라 pill 아톰이 아니다.
 * 비활성은 연회색 위 회색 글자다(흰 글자면 라벨이 배경에 묻혀 왜 못 누르는지가 안 읽힌다).
 */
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
            .background(if (enabled) colors.primary.normal else colors.background.darkgray)
            .pressScaleClickable(onClick = onClick, enabled = enabled)
            .padding(horizontal = 16.dp, vertical = 10.dp),
    ) {
        Text(
            text = text,
            style = UntangleTheme.typography.label2,
            color = if (enabled) colors.staticWhite else colors.label.alternative,
        )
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

/* ===== WhatNow (§7 · §8c) — one pick + reason + 저장 / 다시 작성하기 ===== */

/** WhatNow pick card — 저장은 타 모드처럼 top-level todo commit; CTA는 committed 후 숨김. */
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
                    text = pick.taskTitle ?: stringResource(R.string.chat_what_now_default_title),
                    style = UntangleTheme.typography.title3,
                    color = colors.label.strong,
                )
                SoftTile(
                    label = stringResource(R.string.chat_what_now_reason_label),
                    // 서버가 이유를 비워 보내면 여기서 채운다 — State에 폴백을 넣으면 우리 카피가
                    // 서버 응답인 척 상태에 얹힌다.
                    value = pick.reason.ifBlank {
                        stringResource(R.string.chat_what_now_reason_fallback)
                    },
                    emphasised = false,
                )
                pick.firstStep?.let {
                    SoftTile(
                        label = stringResource(R.string.chat_what_now_first_step_label),
                        value = it,
                        emphasised = true,
                    )
                }

                if (!state.committed) {
                    CtaSection(
                        saveText = stringResource(R.string.chat_cta_save),
                        retryText = stringResource(R.string.chat_cta_rewrite),
                        saveEnabled = true,
                        onSave = { onIntent(ChatContract.Intent.Commit) },
                        onRetry = { onIntent(ChatContract.Intent.Regenerate) },
                    )
                }
            }
        }
    }
}

/* ===== Split pick — 쪼갤 대상 단일 선택 카드(질문 턴 바로 아래) ===== */

/**
 * Split-pick card (Figma 413:11585) — 확정은 선택을 Split 컨텍스트 타깃으로 mount, **no re-add**:
 * 이미 Room에 있어 재추가는 중복 저장이다. [아직 없어] 스킵은 `!onboarding && committed`에서만 —
 * 진입하자마자 뜨는 카드는 그 자체가 플로우의 본 작업이라 건너뛸 대상이 아니고, 온보딩은 어느
 * 경우에도 한 번의 쪼개기를 요구한다.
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
                        // 선택 액션은 행 전체가 소유한다(체크박스만 조준하게 두지 않는다) —
                        // 이 행엔 연필이 없어 병합될 형제 액션도 없다.
                        val onPick = { onIntent(ChatContract.Intent.ToggleSplitPick(task.id)) }
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .rowToggleClickable(onClick = onPick)
                                .heightIn(min = RowMinTouchTarget)
                                .padding(vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(UntangleTheme.dimens.space3),
                        ) {
                            UntangleCheckbox(
                                checked = task.id == state.splitPickId,
                                onToggle = onPick,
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
                            RowMinutesLabel(task.estimatedMinutes)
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
                    text = stringResource(R.string.chat_cta_split_pick),
                    onClick = { onIntent(ChatContract.Intent.ConfirmSplitPick) },
                    modifier = Modifier.fillMaxWidth(),
                    enabled = state.splitPickId != null,
                )
                // 스킵은 BD 저장 직후 턴에만. 온보딩에서 이 카드가 뜨는 경로는 정원 폴백뿐이고
                // 그 재구성은 committed=false라 이미 숨지만, 그 불변식이 리듀서 배치에 달려 있어
                // 온보딩 가드를 남긴다.
                if (!state.onboarding && state.committed) {
                    Text(
                        text = stringResource(R.string.chat_cta_split_skip),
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

/** 온보딩 완주 [홈으로 가기] CTA — 호스트가 시트를 닫는 "chat은 dismiss 미발화" 계약의 유일한 명시적 예외. */
@Composable
internal fun HomeCtaButton(onIntent: (ChatContract.Intent) -> Unit) {
    AiAttachmentRow {
        CardSaveButton(
            text = stringResource(R.string.chat_cta_home),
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
