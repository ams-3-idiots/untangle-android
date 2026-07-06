package com.untangle.feature.chat.presentation

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.BookmarkAdd
import androidx.compose.material.icons.filled.ChevronLeft
import androidx.compose.material.icons.filled.ContentCut
import androidx.compose.material.icons.filled.Psychology
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.TrackChanges
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.untangle.core.designsystem.component.UntangleButton
import com.untangle.core.designsystem.component.UntangleButtonRole
import com.untangle.core.designsystem.component.UntangleButtonSize
import com.untangle.core.designsystem.component.UntangleButtonStyle
import com.untangle.core.designsystem.component.UntangleCard
import com.untangle.core.designsystem.component.UntangleChip
import com.untangle.core.designsystem.component.UntangleChipStyle
import com.untangle.core.designsystem.component.UntangleIconButton
import com.untangle.core.designsystem.component.UntangleIconButtonStyle
import com.untangle.core.designsystem.component.UntangleTextField
import com.untangle.core.designsystem.component.pressScaleClickable
import com.untangle.core.designsystem.theme.UntangleTheme

/**
 * Stateless AI-conversation screen (DESIGN-SPEC §3). Renders the header + context card,
 * the scripted message transcript ([ChatContract.State.messages]) and the input bar,
 * forwarding every user action through [onIntent]. All content is mock — no real AI, no
 * data layer. Stays `internal` (vertical slice).
 *
 * Screen-only composables (chat bubbles, task/answer chip rows and the flow result cards)
 * are declared `private` below — they are chat-specific and not shared, so they live in
 * this Screen file rather than in a separate widget file. Shared atoms come from
 * core:designsystem; the transcript model/reducer lives in `ChatMessage.kt`.
 */
@Composable
internal fun ChatScreen(
    state: ChatContract.State,
    onIntent: (ChatContract.Intent) -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .fillMaxHeight(0.94f)
            .background(UntangleTheme.colors.paper)
            .imePadding(),
    ) {
        ChatHeader(
            context = state.context,
            onBack = { onIntent(ChatContract.Intent.Close) },
            onReset = { onIntent(ChatContract.Intent.Reset) },
        )

        LazyColumn(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f),
            contentPadding = PaddingValues(horizontal = 20.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            itemsIndexed(state.messages) { _, message ->
                ChatMessageItem(message = message, onIntent = onIntent)
            }
        }

        ChatInputBar(
            onSend = { onIntent(ChatContract.Intent.Send(it)) },
            placeholder = "편하게 말해요... 짧게도 괜찮아요",
        )
    }
}

/**
 * Screen-local chat input bar (TEA-293 §4-C — the old designsystem input-bar atom
 * inlined here): an [UntangleTextField] pill between a `paperSunk` Neutral circle
 * (attach/plus) and a 48dp `primaryDeep` Deep send circle, on a white strip with a top
 * hairline. Owns its ephemeral draft text ([rememberSaveable], survives process death);
 * [onSend] receives the trimmed text and the field clears (blank input is ignored).
 *
 * @param onLeadingClick optional action for the leading circle button; when null the
 * button is shown disabled (visual parity with the mockup until a feature wires it).
 */
@Composable
private fun ChatInputBar(
    onSend: (String) -> Unit,
    modifier: Modifier = Modifier,
    placeholder: String = "",
    onLeadingClick: (() -> Unit)? = null,
    enabled: Boolean = true,
) {
    var text by rememberSaveable { mutableStateOf("") }
    val colors = UntangleTheme.colors
    val submit: () -> Unit = {
        val trimmed = text.trim()
        if (trimmed.isNotEmpty()) {
            onSend(trimmed)
            text = ""
        }
    }

    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = modifier
            .fillMaxWidth()
            .background(colors.white)
            .drawBehind {
                drawLine(
                    color = colors.border,
                    start = Offset(0f, 0f),
                    end = Offset(size.width, 0f),
                    strokeWidth = 1.dp.toPx(),
                )
            }
            .padding(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 14.dp),
    ) {
        UntangleIconButton(
            icon = Icons.Filled.Add,
            onClick = onLeadingClick ?: {},
            contentDescription = "추가",
            style = UntangleIconButtonStyle.Neutral,
            size = UntangleTheme.dimens.sendButton,
            enabled = enabled && onLeadingClick != null,
        )

        UntangleTextField(
            value = text,
            onValueChange = { text = it },
            modifier = Modifier
                .weight(1f)
                .padding(horizontal = 8.dp),
            placeholder = placeholder,
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
            keyboardActions = KeyboardActions(onSend = { submit() }),
            enabled = enabled,
        )

        UntangleIconButton(
            icon = Icons.AutoMirrored.Filled.Send,
            onClick = submit,
            contentDescription = "보내기",
            style = UntangleIconButtonStyle.Deep,
            size = UntangleTheme.dimens.sendButton,
            enabled = enabled,
        )
    }
}

/** Header: back pill + title + reset pill, then the context card. */
@Composable
private fun ChatHeader(
    context: String,
    onBack: () -> Unit,
    onReset: () -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = 20.dp, end = 20.dp, top = 18.dp, bottom = 10.dp),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            IconPill(icon = Icons.Filled.ChevronLeft, contentDescription = "뒤로", onClick = onBack)
            Text(
                text = "AI와의 대화",
                style = UntangleTheme.typography.title2,
                color = UntangleTheme.colors.ink,
                modifier = Modifier.weight(1f),
            )
            IconPill(icon = Icons.Filled.Refresh, contentDescription = "대화 초기화", onClick = onReset)
        }

        Spacer(Modifier.height(12.dp))
        ContextCard(context = context)
    }
}

/** 38dp round paper-sunk pill holding a single icon (header controls). */
@Composable
private fun IconPill(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    contentDescription: String,
    onClick: () -> Unit,
) {
    val colors = UntangleTheme.colors
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .pressScaleClickable(onClick = onClick)
            .size(38.dp)
            .clip(UntangleTheme.shapes.pill)
            .background(colors.paperSunk),
    ) {
        Icon(
            imageVector = icon,
            contentDescription = contentDescription,
            tint = colors.ink,
            modifier = Modifier.size(20.dp),
        )
    }
}

/** "대화 중인 항목" card: sage icon tile + label/value. */
@Composable
private fun ContextCard(context: String) {
    val colors = UntangleTheme.colors
    UntangleCard(
        modifier = Modifier.fillMaxWidth(),
        shape = UntangleTheme.shapes.lg,
        contentPadding = PaddingValues(horizontal = 13.dp, vertical = 11.dp),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .size(UntangleTheme.dimens.iconTile)
                    .clip(UntangleTheme.shapes.sm)
                    .background(colors.primaryTint),
            ) {
                Icon(
                    imageVector = Icons.Filled.TrackChanges,
                    contentDescription = null,
                    tint = colors.primaryDeep,
                    modifier = Modifier.size(16.dp),
                )
            }
            Column {
                Text(
                    text = "대화 중인 항목",
                    style = UntangleTheme.typography.caption2,
                    color = colors.inkSoft,
                    fontWeight = FontWeight.Bold,
                )
                Text(
                    text = context,
                    style = UntangleTheme.typography.body3,
                    color = colors.ink,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

/** Dispatch one transcript item to its composable. */
@Composable
private fun ChatMessageItem(
    message: ChatMessage,
    onIntent: (ChatContract.Intent) -> Unit,
) {
    when (message) {
        is ChatMessage.Ai -> AiMessage(message.text)
        is ChatMessage.User -> UserMessage(message.text)
        ChatMessage.Picker -> TaskPickerRow(onIntent)
        is ChatMessage.LavenderChips -> LavenderChipsRow(message.options)
        ChatMessage.BrainResult -> BrainResultCard(
            onApply = { onIntent(ChatContract.Intent.Apply) },
            onSave = { onIntent(ChatContract.Intent.Apply) },
        )
        ChatMessage.SpecifySummary -> SpecifySummaryCard(
            onApply = { onIntent(ChatContract.Intent.Apply) },
            onEdit = { onIntent(ChatContract.Intent.Reset) },
            onSplit = { onIntent(ChatContract.Intent.PickTask(ChatFlow.Split)) },
        )
        is ChatMessage.Split -> SplitWidget(
            answered = message.answered,
            answer = message.answer,
            onAnswer = { onIntent(ChatContract.Intent.SplitAnswer(it)) },
            onStart = { onIntent(ChatContract.Intent.ApplySplit) },
            onSoften = { onIntent(ChatContract.Intent.Soften) },
        )
        ChatMessage.OrganizeSuggestion -> OrganizeSuggestionCard(
            onApply = { onIntent(ChatContract.Intent.Apply) },
            onSave = { onIntent(ChatContract.Intent.Apply) },
            onEdit = { onIntent(ChatContract.Intent.Reset) },
        )
    }
}

/* --------------------------------------------------------------------------------------
 * Chat bubbles (screen-only — chat-specific, so inlined here rather than in designsystem)
 * ------------------------------------------------------------------------------------ */

/**
 * AI co-planner message: a small avatar row ("AI 코플래너") above a white bubble with a
 * hairline, soft card shadow and a radius-16 shape whose top-left corner is tightened
 * to 6dp (DESIGN-SPEC §3).
 */
@Composable
private fun AiMessage(
    text: String,
    modifier: Modifier = Modifier,
) {
    val colors = UntangleTheme.colors
    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .size(UntangleTheme.dimens.avatar)
                    .clip(UntangleTheme.shapes.pill)
                    .background(colors.primaryTint),
            ) {
                Icon(
                    imageVector = Icons.Filled.AutoAwesome,
                    contentDescription = null,
                    tint = colors.primaryDeep,
                    modifier = Modifier.size(14.dp),
                )
            }
            Text(
                text = "AI 코플래너",
                style = UntangleTheme.typography.caption1,
                color = colors.inkSoft,
                fontWeight = FontWeight.Bold,
            )
        }

        val bubbleShape = RoundedCornerShape(topStart = 6.dp, topEnd = 16.dp, bottomEnd = 16.dp, bottomStart = 16.dp)
        Box(
            modifier = Modifier
                .widthIn(max = 300.dp)
                .shadow(UntangleTheme.dimens.cardElevation, bubbleShape, clip = false)
                .clip(bubbleShape)
                .background(colors.white)
                .border(UntangleTheme.dimens.hairline, colors.border, bubbleShape)
                .padding(horizontal = 16.dp, vertical = 13.dp),
        ) {
            Text(
                text = text,
                style = UntangleTheme.typography.body2,
                color = colors.ink,
            )
        }
    }
}

/**
 * User message: right-aligned sage bubble with white text and a radius-16 shape whose
 * bottom-right corner is tightened to 6dp (DESIGN-SPEC §3).
 */
@Composable
private fun UserMessage(
    text: String,
    modifier: Modifier = Modifier,
) {
    val colors = UntangleTheme.colors
    val bubbleShape = RoundedCornerShape(topStart = 16.dp, topEnd = 16.dp, bottomEnd = 6.dp, bottomStart = 16.dp)
    Row(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.End,
    ) {
        Box(
            modifier = Modifier
                .widthIn(max = 300.dp)
                .clip(bubbleShape)
                .background(colors.primary)
                .padding(horizontal = 16.dp, vertical = 12.dp),
        ) {
            Text(
                text = text,
                style = UntangleTheme.typography.body2,
                color = colors.white,
            )
        }
    }
}

/* --------------------------------------------------------------------------------------
 * Chip rows
 * ------------------------------------------------------------------------------------ */

/** Task picker chips shown while idle (브레인덤프 / 쪼개기 / 생각 정리). */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun TaskPickerRow(onIntent: (ChatContract.Intent) -> Unit) {
    FlowRow(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        UntangleChip(
            text = "브레인덤프",
            onClick = { onIntent(ChatContract.Intent.PickTask(ChatFlow.Brain)) },
            style = UntangleChipStyle.Dark,
            leadingIcon = Icons.Filled.Psychology,
            iconTint = UntangleTheme.colors.noteYellow,
        )
        UntangleChip(
            text = "✂️ 쪼개기",
            onClick = { onIntent(ChatContract.Intent.PickTask(ChatFlow.Split)) },
            style = UntangleChipStyle.Primary,
        )
        UntangleChip(
            text = "🗂️ 생각 정리",
            onClick = { onIntent(ChatContract.Intent.PickTask(ChatFlow.Organize)) },
            style = UntangleChipStyle.Mint,
        )
    }
}

/** Inert lavender answer chips (specify options — mock, no state change). */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun LavenderChipsRow(options: List<String>) {
    FlowRow(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        options.forEach { option ->
            UntangleChip(text = option, onClick = {}, style = UntangleChipStyle.Lavender)
        }
    }
}

/* --------------------------------------------------------------------------------------
 * Flow result cards (screen-only) — small building blocks
 * ------------------------------------------------------------------------------------ */

/** Dashed rounded border (used by the "생각 · 그대로 둘게요" tile). */
private fun Modifier.dashedBorder(color: Color, radius: Dp, width: Dp = 1.dp): Modifier = drawBehind {
    drawRoundRect(
        color = color,
        cornerRadius = CornerRadius(radius.toPx()),
        style = Stroke(width = width.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(9f, 7f))),
    )
}

/** Muted section caption inside a result card. */
@Composable
private fun SectionLabel(text: String) {
    Text(
        text = text,
        style = UntangleTheme.typography.caption2,
        color = UntangleTheme.colors.inkSoft,
        fontWeight = FontWeight.Bold,
    )
}

/** Row of flow action buttons (wraps content, left-aligned, 8dp gap). */
@Composable
private fun ActionRow(content: @Composable () -> Unit) {
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) { content() }
}

/* --------------------------------------------------------------------------------------
 * Brain dump result — 걱정 / 생각 / 할 일 three-part card
 * ------------------------------------------------------------------------------------ */

@Composable
private fun BrainResultCard(
    onApply: () -> Unit,
    onSave: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = UntangleTheme.colors
    UntangleCard(modifier = modifier.fillMaxWidth()) {
        Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
            // 걱정 → 할 일로 변환
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                SectionLabel("걱정 → 할 일로 바꿨어요")
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(11.dp))
                        .background(colors.paper)
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(
                            text = "뭐부터 해야 할지 모르겠어요",
                            style = UntangleTheme.typography.body3,
                            color = colors.inkSoft,
                            textDecoration = TextDecoration.LineThrough,
                        )
                        Text(
                            text = "→ 포트폴리오 화면 하나만 30분 손보기",
                            style = UntangleTheme.typography.body3,
                            color = colors.ink,
                            fontWeight = FontWeight.Bold,
                        )
                    }
                }
            }

            // 생각 · 그대로 둘게요 (dashed)
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                SectionLabel("생각 · 그대로 둘게요 💭")
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .dashedBorder(colors.borderStrong, radius = 11.dp)
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                ) {
                    Text(
                        text = "머리가 터질 것 같은 기분 — 지금은 그냥 느껴도 괜찮아요.",
                        style = UntangleTheme.typography.body3,
                        color = colors.inkSoft,
                    )
                }
            }

            // 할 일
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                SectionLabel("할 일 ✅")
                listOf("이력서에 최신 경력 추가하기", "자기소개서 초안 쓰기").forEach { task ->
                    TaskTile(task)
                }
            }

            ActionRow {
                UntangleButton(
                    text = "오늘에 올리기",
                    onClick = onApply,
                    style = UntangleButtonStyle.Solid,
                    role = UntangleButtonRole.Primary,
                    size = UntangleButtonSize.Large,
                )
                UntangleButton(
                    text = "정리함에 저장",
                    onClick = onSave,
                    style = UntangleButtonStyle.Solid,
                    role = UntangleButtonRole.Secondary,
                    size = UntangleButtonSize.Large,
                    leadingIcon = Icons.Filled.BookmarkAdd,
                )
            }
        }
    }
}

@Composable
private fun TaskTile(text: String) {
    val colors = UntangleTheme.colors
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(11.dp))
            .background(colors.primaryTint)
            .padding(horizontal = 12.dp, vertical = 10.dp),
    ) {
        Text(
            text = text,
            style = UntangleTheme.typography.body3,
            color = colors.primaryDeep,
            fontWeight = FontWeight.Bold,
        )
    }
}

/* --------------------------------------------------------------------------------------
 * Specify — one-line summary card
 * ------------------------------------------------------------------------------------ */

@Composable
private fun SpecifySummaryCard(
    onApply: () -> Unit,
    onEdit: () -> Unit,
    onSplit: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = UntangleTheme.colors
    UntangleCard(modifier = modifier.fillMaxWidth()) {
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            SectionLabel("한 줄로 정리하면")
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(11.dp))
                    .background(colors.paper)
                    .padding(horizontal = 12.dp, vertical = 12.dp),
            ) {
                Text(
                    text = "이번 주말까지, 프로젝트 3개를 먼저 보여주는 포트폴리오 만들기",
                    style = UntangleTheme.typography.subtitle2,
                    color = colors.ink,
                    fontWeight = FontWeight.Bold,
                )
            }
            ActionRow {
                UntangleButton(
                    text = "이대로 적용",
                    onClick = onApply,
                    style = UntangleButtonStyle.Solid,
                    role = UntangleButtonRole.Primary,
                    size = UntangleButtonSize.Large,
                )
                UntangleButton(
                    text = "수정",
                    onClick = onEdit,
                    style = UntangleButtonStyle.Solid,
                    role = UntangleButtonRole.Assistive,
                    size = UntangleButtonSize.Large,
                )
                UntangleChip(
                    text = "쪼개기",
                    onClick = onSplit,
                    style = UntangleChipStyle.Primary,
                    leadingIcon = Icons.Filled.ContentCut,
                )
            }
        }
    }
}

/* --------------------------------------------------------------------------------------
 * Split — first-step emphasis + follow-up steps
 * ------------------------------------------------------------------------------------ */

@Composable
private fun SplitWidget(
    answered: Boolean,
    answer: String?,
    onAnswer: (String) -> Unit,
    onStart: () -> Unit,
    onSoften: () -> Unit,
    modifier: Modifier = Modifier,
) {
    if (!answered) {
        Column(
            modifier = modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            SPLIT_ANSWERS.forEach { option ->
                UntangleChip(
                    text = option,
                    onClick = { onAnswer(option) },
                    style = UntangleChipStyle.Primary,
                )
            }
        }
        return
    }

    val colors = UntangleTheme.colors
    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        answer?.let { UserMessage(it) }
        AiMessage("좋아요. 딱 하나, 지금 할 수 있는 첫 단계부터 시작해요.")

        // 지금 첫 단계 emphasis card
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(13.dp))
                .background(colors.primaryTint)
                .border(1.5.dp, colors.primary, RoundedCornerShape(13.dp))
                .padding(14.dp),
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Box(
                    modifier = Modifier
                        .clip(UntangleTheme.shapes.pill)
                        .background(colors.primary)
                        .padding(horizontal = 10.dp, vertical = 4.dp),
                ) {
                    Text(
                        text = "지금 첫 단계",
                        style = UntangleTheme.typography.caption2,
                        color = colors.white,
                        fontWeight = FontWeight.Bold,
                    )
                }
                Text(
                    text = "메모장을 열고 보여주고 싶은 프로젝트 3개 이름만 적기",
                    style = UntangleTheme.typography.subtitle2,
                    color = colors.ink,
                    fontWeight = FontWeight.Bold,
                )
            }
        }

        // 후속 단계 (muted, numbered)
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            SectionLabel("그 다음엔 천천히")
            FollowUpStep(1, "각 프로젝트에서 자랑하고 싶은 화면 1개 고르기")
            FollowUpStep(2, "소개 문장 한 줄씩 쓰기")
        }

        ActionRow {
            UntangleButton(
                text = "첫 단계만 시작",
                onClick = onStart,
                style = UntangleButtonStyle.Solid,
                role = UntangleButtonRole.Primary,
                size = UntangleButtonSize.Large,
            )
            UntangleButton(
                text = "더 가볍게",
                onClick = onSoften,
                style = UntangleButtonStyle.Solid,
                role = UntangleButtonRole.Assistive,
                size = UntangleButtonSize.Large,
            )
        }
    }
}

@Composable
private fun FollowUpStep(number: Int, text: String) {
    val colors = UntangleTheme.colors
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(11.dp))
            .background(colors.paper)
            .padding(horizontal = 12.dp, vertical = 10.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = "$number",
            style = UntangleTheme.typography.caption1,
            color = colors.inkSoft,
            fontWeight = FontWeight.Bold,
        )
        Text(
            text = text,
            style = UntangleTheme.typography.body3,
            color = colors.inkSoft,
        )
    }
}

/* --------------------------------------------------------------------------------------
 * Organize — priority reassignment suggestions
 * ------------------------------------------------------------------------------------ */

@Composable
private fun OrganizeSuggestionCard(
    onApply: () -> Unit,
    onSave: () -> Unit,
    onEdit: () -> Unit,
    modifier: Modifier = Modifier,
) {
    UntangleCard(modifier = modifier.fillMaxWidth()) {
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            SectionLabel("이렇게 옮겨봤어요")
            ReassignRow("자기소개서 초안 쓰기", "중요", "지금 가장 중요")
            ReassignRow("방 정리해야지", "언젠가 · 가벼움", "여유 될 때")
            ActionRow {
                UntangleButton(
                    text = "이대로 적용",
                    onClick = onApply,
                    style = UntangleButtonStyle.Solid,
                    role = UntangleButtonRole.Primary,
                    size = UntangleButtonSize.Large,
                )
                UntangleButton(
                    text = "정리함에 저장",
                    onClick = onSave,
                    style = UntangleButtonStyle.Solid,
                    role = UntangleButtonRole.Secondary,
                    size = UntangleButtonSize.Large,
                    leadingIcon = Icons.Filled.BookmarkAdd,
                )
                UntangleButton(
                    text = "수정",
                    onClick = onEdit,
                    style = UntangleButtonStyle.Solid,
                    role = UntangleButtonRole.Assistive,
                    size = UntangleButtonSize.Large,
                )
            }
        }
    }
}

@Composable
private fun ReassignRow(title: String, from: String, to: String) {
    val colors = UntangleTheme.colors
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(11.dp))
            .background(colors.paper)
            .padding(horizontal = 12.dp, vertical = 10.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = title,
            style = UntangleTheme.typography.body3,
            color = colors.ink,
            fontWeight = FontWeight.Bold,
            modifier = Modifier.padding(end = 4.dp),
        )
        Text(text = from, style = UntangleTheme.typography.caption2, color = colors.inkSoft)
        Icon(
            imageVector = Icons.AutoMirrored.Filled.ArrowForward,
            contentDescription = "→",
            tint = colors.primaryDeep,
            modifier = Modifier.size(14.dp),
        )
        Text(text = to, style = UntangleTheme.typography.caption2, color = colors.primaryDeep, fontWeight = FontWeight.Bold)
    }
}
