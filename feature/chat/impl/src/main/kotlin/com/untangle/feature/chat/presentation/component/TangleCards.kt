package com.untangle.feature.chat.presentation.component

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.untangle.core.designsystem.component.UntangleCard
import com.untangle.core.designsystem.component.UntangleIconSize
import com.untangle.core.designsystem.component.pressScaleClickable
import com.untangle.core.designsystem.icon.UntangleIcons
import com.untangle.core.designsystem.theme.UntangleTheme
import com.untangle.core.ui.component.clockLabel
import com.untangle.feature.chat.R
import com.untangle.feature.chat.domain.model.TANGLE_SKIP_ANSWER
import com.untangle.feature.chat.domain.model.TangleItem
import com.untangle.feature.chat.domain.model.TangleProposal
import com.untangle.feature.chat.domain.model.toPlannedDateOrNull
import com.untangle.feature.chat.domain.model.toPlannedTimeOrNull
import com.untangle.feature.chat.presentation.contract.ChatContract
import com.untangle.feature.chat.presentation.contract.state.MessageUiState
import com.untangle.feature.chat.presentation.contract.state.ProposalStatus
import com.untangle.feature.chat.presentation.util.plannedDateLabel
import java.time.LocalDate

/* ===== 제안 카드 (피그마 D11 · Proposal Card 203:1205) ===== */

private enum class ProposalAction { Add, Change, Delete, ToPlan, ToTodo }

private fun TangleProposal.action(): ProposalAction = when (proposalType) {
    "create_todo", "create_plan" -> ProposalAction.Add
    "delete_todo", "delete_plan" -> ProposalAction.Delete
    "move_todo_to_plan" -> ProposalAction.ToPlan
    "move_plan_to_todo" -> ProposalAction.ToTodo
    else -> ProposalAction.Change
}

/** 변경 줄 하나 — [from]이 null이면 새 값만 보인다(추가·삭제 카드, 또는 비어 있던 칸). */
private data class ChangeLine(val label: String, val from: String?, val to: String)

private data class SubtaskLine(val title: String, val isNew: Boolean)

/**
 * 카드 하나 = 상위 항목 하나의 변경. 제목은 항목 이름(제목을 바꾸면 이전 이름 — 본문에 제목 줄이 생긴다),
 * 오른쪽 위에 동작 태그, 본문은 바뀐 칸만 이전 → 이후, 하위 작업은 최종 목록에 새 줄만 "새로".
 * 삭제 카드는 수락 버튼만 빨강이다.
 */
@Composable
internal fun ProposalCardView(
    card: MessageUiState.ProposalCard,
    onIntent: (ChatContract.Intent) -> Unit,
) {
    val colors = UntangleTheme.colors
    val proposal = card.proposal
    val action = proposal.action()
    val before = proposal.content?.before
    val after = proposal.content?.after
    val shown = before ?: after
    val lines = changeLines(action, before, after)
    val subtasks = subtaskLines(action, before, after)
    UntangleCard(
        modifier = Modifier.fillMaxWidth(),
        shape = UntangleTheme.shapes.md,
        contentPadding = PaddingValues(UntangleTheme.dimens.space4),
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(UntangleTheme.dimens.space3)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(UntangleTheme.dimens.space3),
            ) {
                IconTile(if ((after ?: before)?.isPlan == true) UntangleIcons.Calendar else UntangleIcons.Checkboard)
                Text(
                    text = shown?.title.orEmpty(),
                    style = UntangleTheme.typography.subtitle1,
                    color = colors.label.normal,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                ActionTag(action)
            }
            if (lines.isNotEmpty()) {
                Column(verticalArrangement = Arrangement.spacedBy(UntangleTheme.dimens.space2)) {
                    lines.forEach { line -> ChangeLineRow(line) }
                }
            }
            if (subtasks.isNotEmpty()) {
                Column {
                    subtasks.forEachIndexed { index, subtask -> SubtaskLineRow(index + 1, subtask) }
                }
            }
            ProposalFooter(card = card, destructive = action == ProposalAction.Delete, onIntent = onIntent)
        }
    }
}

@Composable
private fun IconTile(icon: ImageVector) {
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .size(34.dp)
            .clip(UntangleTheme.shapes.sm)
            .background(UntangleTheme.colors.background.lightViolet),
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = UntangleTheme.colors.primary.dark,
            modifier = Modifier.size(UntangleIconSize.small),
        )
    }
}

@Composable
private fun ActionTag(action: ProposalAction) {
    val colors = UntangleTheme.colors
    val neutral = action == ProposalAction.Delete
    Text(
        text = stringResource(
            when (action) {
                ProposalAction.Add -> R.string.chat_proposal_tag_add
                ProposalAction.Change -> R.string.chat_proposal_tag_change
                ProposalAction.Delete -> R.string.chat_proposal_tag_delete
                ProposalAction.ToPlan -> R.string.chat_proposal_tag_to_plan
                ProposalAction.ToTodo -> R.string.chat_proposal_tag_to_todo
            },
        ),
        style = UntangleTheme.typography.caption1,
        color = if (neutral) colors.label.neutral else colors.primary.dark,
        modifier = Modifier
            .clip(UntangleTheme.shapes.pill)
            .background(if (neutral) colors.background.darkgray else colors.background.lightViolet)
            .padding(horizontal = UntangleTheme.dimens.space2, vertical = UntangleTheme.dimens.space1),
    )
}

@Composable
private fun ChangeLineRow(line: ChangeLine) {
    val colors = UntangleTheme.colors
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(UntangleTheme.dimens.space2),
    ) {
        Text(
            text = line.label,
            style = UntangleTheme.typography.caption1,
            color = colors.label.alternative,
            modifier = Modifier.width(56.dp),
        )
        if (line.from != null) {
            Text(
                text = line.from,
                style = UntangleTheme.typography.caption1.copy(textDecoration = TextDecoration.LineThrough),
                color = colors.label.assistive,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f, fill = false),
            )
            Icon(
                imageVector = UntangleIcons.ArrowRight,
                contentDescription = null,
                tint = colors.label.assistive,
                modifier = Modifier.size(12.dp),
            )
        }
        Text(
            text = line.to,
            style = UntangleTheme.typography.caption1.copy(fontWeight = FontWeight.SemiBold),
            color = colors.primary.normal,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f, fill = false),
        )
    }
}

@Composable
private fun SubtaskLineRow(number: Int, subtask: SubtaskLine) {
    val colors = UntangleTheme.colors
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(UntangleTheme.dimens.space3),
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = UntangleTheme.dimens.space1),
    ) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .size(22.dp)
                .clip(CircleShape)
                .background(colors.background.lightViolet),
        ) {
            Text(text = number.toString(), style = UntangleTheme.typography.caption2, color = colors.primary.dark)
        }
        Text(
            text = subtask.title,
            style = UntangleTheme.typography.body3,
            color = colors.label.normal,
            modifier = Modifier.weight(1f),
        )
        if (subtask.isNew) {
            Text(
                text = stringResource(R.string.chat_proposal_subtask_new),
                style = UntangleTheme.typography.caption2,
                color = colors.label.alternative,
            )
        }
    }
}

@Composable
private fun ProposalFooter(
    card: MessageUiState.ProposalCard,
    destructive: Boolean,
    onIntent: (ChatContract.Intent) -> Unit,
) {
    val colors = UntangleTheme.colors
    when (card.status) {
        ProposalStatus.PENDING -> Row(horizontalArrangement = Arrangement.spacedBy(UntangleTheme.dimens.space2)) {
            CardButton(
                text = stringResource(R.string.chat_proposal_reject),
                background = colors.background.gray,
                content = colors.label.neutral,
                modifier = Modifier.weight(1f),
                onClick = { onIntent(ChatContract.Intent.RejectProposal(card.id)) },
            )
            CardButton(
                text = stringResource(R.string.chat_proposal_accept),
                background = if (destructive) colors.redVivid else colors.primary.normal,
                content = colors.staticWhite,
                modifier = Modifier.weight(1f),
                onClick = { onIntent(ChatContract.Intent.AcceptProposal(card.id)) },
            )
        }
        ProposalStatus.APPLYING -> StatusLine(stringResource(R.string.chat_proposal_applying), colors.label.alternative)
        ProposalStatus.ACCEPTED -> Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(UntangleTheme.dimens.space3),
        ) {
            StatusLine(stringResource(R.string.chat_proposal_accepted), colors.primary.normal, Modifier.weight(1f))
            if (card.proposal.action() != ProposalAction.Delete) {
                Text(
                    text = stringResource(
                        if (card.placedFor == null) R.string.chat_save_notice_open_todo else R.string.chat_save_notice_open_plan,
                    ),
                    style = UntangleTheme.typography.caption1,
                    color = colors.label.strong,
                    modifier = Modifier.pressScaleClickable(
                        onClick = { onIntent(ChatContract.Intent.OpenPlacement(card.placedFor)) },
                        role = Role.Button,
                    ),
                )
            }
        }
        ProposalStatus.REJECTED -> StatusLine(stringResource(R.string.chat_proposal_rejected), colors.label.assistive)
        ProposalStatus.FAILED -> Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(UntangleTheme.dimens.space3),
        ) {
            StatusLine(stringResource(R.string.chat_proposal_failed), colors.redVivid, Modifier.weight(1f))
            CardButton(
                text = stringResource(R.string.chat_proposal_retry),
                background = colors.background.gray,
                content = colors.label.neutral,
                onClick = { onIntent(ChatContract.Intent.AcceptProposal(card.id)) },
            )
        }
    }
}

@Composable
private fun StatusLine(text: String, color: Color, modifier: Modifier = Modifier) {
    Box(contentAlignment = Alignment.CenterStart, modifier = modifier.heightIn(min = 40.dp)) {
        Text(text = text, style = UntangleTheme.typography.label2, color = color)
    }
}

@Composable
private fun CardButton(
    text: String,
    background: Color,
    content: Color,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) {
    val colors = UntangleTheme.colors
    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .heightIn(min = 40.dp)
            .clip(UntangleTheme.shapes.sm)
            .background(if (enabled) background else colors.background.darkgray)
            .pressScaleClickable(onClick = onClick, enabled = enabled, role = Role.Button)
            .padding(horizontal = UntangleTheme.dimens.space4, vertical = UntangleTheme.dimens.space2),
    ) {
        Text(
            text = text,
            style = UntangleTheme.typography.label2,
            color = if (enabled) content else colors.label.alternative,
        )
    }
}

/** 추가는 새 값만, 삭제는 지울 항목의 값만, 변경·옮기기는 바뀐 칸만 이전 → 이후. */
@Composable
private fun changeLines(action: ProposalAction, before: TangleItem?, after: TangleItem?): List<ChangeLine> {
    val context = LocalContext.current
    val today = remember { LocalDate.now() }
    val none = stringResource(R.string.chat_card_edit_date_none)
    val labels = FieldLabels(
        title = stringResource(R.string.chat_proposal_field_title),
        date = stringResource(R.string.chat_proposal_field_date),
        time = stringResource(R.string.chat_proposal_field_time),
        estimate = stringResource(R.string.chat_proposal_field_estimate),
        reminder = stringResource(R.string.chat_proposal_field_reminder),
        memo = stringResource(R.string.chat_proposal_field_memo),
    )
    fun date(item: TangleItem?): String? = item?.date.toPlannedDateOrNull()?.let { context.plannedDateLabel(it, today) }
    fun time(item: TangleItem?): String? = item?.time.toPlannedTimeOrNull()?.let { context.clockLabel(it) }
    fun estimate(item: TangleItem?): String? =
        item?.estimatedMinutes?.takeIf { it > 0 }?.let { context.getString(R.string.chat_proposal_minutes, it) }
    fun reminder(item: TangleItem?): String? = item?.reminderMinutesBefore?.let {
        if (it == 0) context.getString(R.string.chat_proposal_reminder_at_start)
        else context.getString(R.string.chat_proposal_reminder_before, it)
    }
    fun memo(item: TangleItem?): String? = item?.memo?.takeIf(String::isNotBlank)

    val fields: List<Pair<String, (TangleItem?) -> String?>> = listOf(
        labels.date to ::date,
        labels.time to ::time,
        labels.estimate to ::estimate,
        labels.reminder to ::reminder,
        labels.memo to ::memo,
    )
    return when (action) {
        ProposalAction.Add -> fields.mapNotNull { (label, read) -> read(after)?.let { ChangeLine(label, null, it) } }
        ProposalAction.Delete -> fields.mapNotNull { (label, read) -> read(before)?.let { ChangeLine(label, null, it) } }
        ProposalAction.Change, ProposalAction.ToPlan, ProposalAction.ToTodo -> buildList {
            val oldTitle = before?.title
            val newTitle = after?.title
            if (oldTitle != null && newTitle != null && oldTitle != newTitle) add(ChangeLine(labels.title, oldTitle, newTitle))
            fields.forEach { (label, read) ->
                val from = read(before)
                val to = read(after)
                if (from != to) add(ChangeLine(label, from ?: none, to ?: none))
            }
        }
    }
}

private class FieldLabels(
    val title: String,
    val date: String,
    val time: String,
    val estimate: String,
    val reminder: String,
    val memo: String,
)

/** 추가·삭제는 목록 전부, 변경은 목록이 바뀐 때만 최종 목록(기존에 없던 줄만 "새로"). */
private fun subtaskLines(action: ProposalAction, before: TangleItem?, after: TangleItem?): List<SubtaskLine> {
    val beforeSubtasks = before?.subtasks.orEmpty()
    val afterSubtasks = after?.subtasks.orEmpty()
    return when (action) {
        ProposalAction.Add -> afterSubtasks.mapNotNull { s -> s.title?.let { SubtaskLine(it, isNew = true) } }
        ProposalAction.Delete -> beforeSubtasks.mapNotNull { s -> s.title?.let { SubtaskLine(it, isNew = false) } }
        else -> {
            val changed = beforeSubtasks.map { it.id to it.title } != afterSubtasks.map { it.id to it.title }
            if (!changed) return emptyList()
            val existingIds = beforeSubtasks.mapNotNull { it.id }.toSet()
            afterSubtasks.mapNotNull { s -> s.title?.let { SubtaskLine(it, isNew = s.id == null || s.id !in existingIds) } }
        }
    }
}

/* ===== 질문 카드 ===== */

/**
 * 질문 1~3개를 ‹ › 로 넘겨보며 선택지를 고르거나 직접 적는다. 모두 답하면 "답변 보내기"가 한 번에 보낸다.
 * 보낸 카드와 새 메시지로 넘어간 카드는 읽기만 한다.
 */
@Composable
internal fun QuestionCardView(
    card: MessageUiState.QuestionCard,
    loading: Boolean,
    onIntent: (ChatContract.Intent) -> Unit,
) {
    val colors = UntangleTheme.colors
    val index = card.index.coerceIn(0, card.questions.lastIndex)
    val question = card.questions[index]
    val answer = card.answers[question.questionId]
    val editable = card.answerable
    UntangleCard(
        modifier = Modifier.fillMaxWidth(),
        shape = UntangleTheme.shapes.md,
        contentPadding = PaddingValues(UntangleTheme.dimens.space4),
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(UntangleTheme.dimens.space3)) {
            if (card.questions.size > 1) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(UntangleTheme.dimens.space2),
                ) {
                    PagerArrow(
                        icon = UntangleIcons.ArrowLeft,
                        description = stringResource(R.string.chat_question_cd_previous),
                        enabled = index > 0,
                        onClick = { onIntent(ChatContract.Intent.ShowQuestion(card.id, index - 1)) },
                    )
                    Text(
                        text = stringResource(R.string.chat_question_page, index + 1, card.questions.size),
                        style = UntangleTheme.typography.caption1,
                        color = colors.label.alternative,
                    )
                    PagerArrow(
                        icon = UntangleIcons.ArrowRight,
                        description = stringResource(R.string.chat_question_cd_next),
                        enabled = index < card.questions.lastIndex,
                        onClick = { onIntent(ChatContract.Intent.ShowQuestion(card.id, index + 1)) },
                    )
                }
                Row(horizontalArrangement = Arrangement.spacedBy(UntangleTheme.dimens.space1)) {
                    card.questions.indices.forEach { position ->
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .height(3.dp)
                                .clip(UntangleTheme.shapes.pill)
                                .background(if (position <= index) colors.primary.normal else colors.line.light),
                        )
                    }
                }
            }
            Text(text = question.text.orEmpty(), style = UntangleTheme.typography.subtitle2, color = colors.label.normal)
            Column(verticalArrangement = Arrangement.spacedBy(UntangleTheme.dimens.space2)) {
                question.options.orEmpty().forEach { option ->
                    key(option.optionId) {
                        AnswerChoice(
                            text = option.text.orEmpty(),
                            selected = answer?.optionId == option.optionId,
                            enabled = editable,
                            onClick = {
                                onIntent(ChatContract.Intent.SelectQuestionOption(card.id, question.questionId, option.optionId))
                            },
                        )
                    }
                }
                val written = answer?.text?.takeIf { answer.optionId == null }
                if (editable) {
                    FreeTextRow(
                        // 질문이 바뀌면 적던 글을 버린다.
                        key = "${card.id}#${question.questionId}",
                        written = written?.takeUnless { it == TANGLE_SKIP_ANSWER },
                        onSubmit = { onIntent(ChatContract.Intent.AnswerQuestionText(card.id, question.questionId, it)) },
                    )
                } else if (written != null) {
                    AnswerChoice(
                        text = if (written == TANGLE_SKIP_ANSWER) stringResource(R.string.chat_question_skipped) else written,
                        selected = true,
                        enabled = false,
                        onClick = {},
                    )
                }
            }
            if (editable) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = stringResource(R.string.chat_question_skip),
                        style = UntangleTheme.typography.label2,
                        color = colors.label.alternative,
                        modifier = Modifier
                            .weight(1f)
                            .pressScaleClickable(
                                onClick = { onIntent(ChatContract.Intent.SkipQuestion(card.id, question.questionId)) },
                                role = Role.Button,
                            )
                            .padding(vertical = UntangleTheme.dimens.space2),
                    )
                    CardButton(
                        text = stringResource(R.string.chat_question_submit),
                        background = colors.primary.normal,
                        content = colors.staticWhite,
                        enabled = card.complete && !loading,
                        onClick = { onIntent(ChatContract.Intent.SubmitAnswers(card.id)) },
                    )
                }
            } else {
                Text(
                    text = stringResource(if (card.submitted) R.string.chat_question_submitted else R.string.chat_question_closed),
                    style = UntangleTheme.typography.caption1,
                    color = colors.label.alternative,
                )
            }
        }
    }
}

@Composable
private fun PagerArrow(icon: ImageVector, description: String, enabled: Boolean, onClick: () -> Unit) {
    Icon(
        imageVector = icon,
        contentDescription = description,
        tint = if (enabled) UntangleTheme.colors.label.normal else UntangleTheme.colors.label.disable,
        modifier = Modifier
            .size(UntangleIconSize.small)
            .pressScaleClickable(onClick = onClick, enabled = enabled),
    )
}

@Composable
private fun AnswerChoice(text: String, selected: Boolean, enabled: Boolean, onClick: () -> Unit) {
    val colors = UntangleTheme.colors
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 44.dp)
            .clip(UntangleTheme.shapes.sm)
            .background(if (selected) colors.background.lightViolet else colors.background.gray)
            .pressScaleClickable(onClick = onClick, enabled = enabled, role = Role.RadioButton)
            .padding(horizontal = UntangleTheme.dimens.space4, vertical = UntangleTheme.dimens.space2),
    ) {
        Text(
            text = text,
            style = UntangleTheme.typography.body3.let { if (selected) it.copy(fontWeight = FontWeight.SemiBold) else it },
            color = if (selected) colors.primary.dark else colors.label.normal,
            modifier = Modifier.weight(1f),
        )
        if (selected) {
            Icon(
                imageVector = UntangleIcons.Check,
                contentDescription = null,
                tint = colors.primary.dark,
                modifier = Modifier.size(UntangleIconSize.small),
            )
        }
    }
}

/** 직접 적기 — 누르면 입력 줄이 열리고, 완료 표시나 키보드 완료로 그 질문의 답이 된다. */
@Composable
private fun FreeTextRow(key: String, written: String?, onSubmit: (String) -> Unit) {
    val colors = UntangleTheme.colors
    var writing by rememberSaveable(key) { mutableStateOf(false) }
    var draft by rememberSaveable(key) { mutableStateOf(written.orEmpty()) }
    if (!writing) {
        AnswerChoice(
            text = written ?: stringResource(R.string.chat_question_write),
            selected = written != null,
            enabled = true,
            onClick = { writing = true },
        )
        return
    }
    val submit = {
        if (draft.isNotBlank()) {
            onSubmit(draft)
            writing = false
        }
    }
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(UntangleTheme.dimens.space2),
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 44.dp)
            .clip(UntangleTheme.shapes.sm)
            .border(UntangleTheme.dimens.hairline, colors.primary.light, UntangleTheme.shapes.sm)
            .background(colors.background.basic)
            .padding(horizontal = UntangleTheme.dimens.space4, vertical = UntangleTheme.dimens.space2),
    ) {
        Box(modifier = Modifier.weight(1f)) {
            if (draft.isEmpty()) {
                Text(
                    text = stringResource(R.string.chat_question_write),
                    style = UntangleTheme.typography.body3,
                    color = colors.label.assistive,
                )
            }
            BasicTextField(
                value = draft,
                onValueChange = { draft = it },
                textStyle = UntangleTheme.typography.body3.copy(color = colors.label.normal),
                cursorBrush = SolidColor(colors.primary.normal),
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                keyboardActions = KeyboardActions(onDone = { submit() }),
                modifier = Modifier.fillMaxWidth(),
            )
        }
        Icon(
            imageVector = UntangleIcons.Check,
            contentDescription = stringResource(R.string.chat_question_cd_write_done),
            tint = if (draft.isNotBlank()) colors.primary.normal else colors.label.disable,
            modifier = Modifier
                .size(UntangleIconSize.medium)
                .pressScaleClickable(onClick = submit, enabled = draft.isNotBlank()),
        )
    }
}

/* ===== 오늘 브리핑 (피그마 D12 · Briefing Card 521:780) ===== */

/** 제안이 아닌 정보 카드 — 위는 계획(시간순), 아래는 할 일. 거절·수락이 없다. */
@Composable
internal fun BriefingCardView(card: MessageUiState.BriefingCard) {
    val colors = UntangleTheme.colors
    val context = LocalContext.current
    val plans = card.briefing.plans.orEmpty()
    val todos = card.briefing.todos.orEmpty()
    UntangleCard(
        modifier = Modifier.fillMaxWidth(),
        shape = UntangleTheme.shapes.md,
        contentPadding = PaddingValues(UntangleTheme.dimens.space4),
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(UntangleTheme.dimens.space2)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(UntangleTheme.dimens.space3),
            ) {
                IconTile(UntangleIcons.Tangle)
                Text(
                    text = stringResource(R.string.chat_briefing_title),
                    style = UntangleTheme.typography.subtitle1,
                    color = colors.label.normal,
                )
            }
            if (plans.isNotEmpty()) {
                BriefingSectionLabel(stringResource(R.string.chat_briefing_plans))
                plans.forEach { plan ->
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(UntangleTheme.dimens.space3),
                        modifier = Modifier.padding(vertical = UntangleTheme.dimens.space1),
                    ) {
                        Text(
                            text = plan.time.toPlannedTimeOrNull()?.let { context.clockLabel(it) }.orEmpty(),
                            style = UntangleTheme.typography.caption1,
                            color = colors.primary.dark,
                            modifier = Modifier.width(64.dp),
                        )
                        Box(
                            modifier = Modifier
                                .width(3.dp)
                                .height(28.dp)
                                .clip(UntangleTheme.shapes.xxs)
                                .background(colors.primary.normal),
                        )
                        Text(
                            text = plan.title.orEmpty(),
                            style = UntangleTheme.typography.body3,
                            color = colors.label.normal,
                            modifier = Modifier.weight(1f),
                        )
                    }
                }
            }
            if (plans.isNotEmpty() && todos.isNotEmpty()) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(UntangleTheme.dimens.hairline)
                        .background(colors.line.light),
                )
            }
            if (todos.isNotEmpty()) {
                BriefingSectionLabel(stringResource(R.string.chat_briefing_todos))
                todos.forEach { todo ->
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(UntangleTheme.dimens.space3),
                        modifier = Modifier.padding(vertical = UntangleTheme.dimens.space1),
                    ) {
                        Box(
                            modifier = Modifier
                                .size(18.dp)
                                .border(UntangleTheme.dimens.hairline, colors.line.normal, CircleShape),
                        )
                        Text(
                            text = todo.title.orEmpty(),
                            style = UntangleTheme.typography.body3,
                            color = colors.label.normal,
                            modifier = Modifier.weight(1f),
                        )
                        todo.estimatedMinutes?.takeIf { it > 0 }?.let {
                            Text(
                                text = stringResource(R.string.chat_proposal_minutes, it),
                                style = UntangleTheme.typography.caption2,
                                color = colors.label.alternative,
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun BriefingSectionLabel(text: String) {
    Text(text = text, style = UntangleTheme.typography.caption2, color = UntangleTheme.colors.label.alternative)
}
