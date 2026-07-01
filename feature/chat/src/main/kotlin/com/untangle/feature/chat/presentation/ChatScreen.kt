package com.untangle.feature.chat.presentation

import androidx.compose.foundation.background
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ChevronLeft
import androidx.compose.material.icons.filled.Psychology
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.TrackChanges
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.untangle.core.designsystem.component.UntangleCard
import com.untangle.core.designsystem.component.UntangleChip
import com.untangle.core.designsystem.component.UntangleChipStyle
import com.untangle.core.designsystem.component.UntangleInputBar
import com.untangle.core.designsystem.component.pressScaleClickable
import com.untangle.core.designsystem.theme.UntangleTheme

/**
 * Stateless AI-conversation screen (DESIGN-SPEC §3). Renders the header + context card,
 * the scripted message transcript ([ChatState.messages]) and the input bar, forwarding
 * every user action through [onIntent]. All content is mock — no real AI, no data
 * layer. Stays `internal` (vertical slice).
 */
@Composable
internal fun ChatScreen(
    state: ChatState,
    onIntent: (ChatIntent) -> Unit,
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
            onBack = { onIntent(ChatIntent.Close) },
            onReset = { onIntent(ChatIntent.Reset) },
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

        UntangleInputBar(
            onSend = { onIntent(ChatIntent.Send(it)) },
            placeholder = "편하게 말해요... 짧게도 괜찮아요",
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
                style = UntangleTheme.typography.headlineMedium,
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
                    .background(colors.sageTint),
            ) {
                Icon(
                    imageVector = Icons.Filled.TrackChanges,
                    contentDescription = null,
                    tint = colors.sageDeep,
                    modifier = Modifier.size(16.dp),
                )
            }
            Column {
                Text(
                    text = "대화 중인 항목",
                    style = UntangleTheme.typography.labelSmall,
                    color = colors.inkSoft,
                    fontWeight = FontWeight.Bold,
                )
                Text(
                    text = context,
                    style = UntangleTheme.typography.bodySmall,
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
    onIntent: (ChatIntent) -> Unit,
) {
    when (message) {
        is ChatMessage.Ai -> AiMessage(message.text)
        is ChatMessage.User -> UserMessage(message.text)
        ChatMessage.Picker -> TaskPickerRow(onIntent)
        is ChatMessage.LavenderChips -> LavenderChipsRow(message.options)
        ChatMessage.BrainResult -> BrainResultCard(
            onApply = { onIntent(ChatIntent.Apply) },
            onSave = { onIntent(ChatIntent.Apply) },
        )
        ChatMessage.SpecifySummary -> SpecifySummaryCard(
            onApply = { onIntent(ChatIntent.Apply) },
            onEdit = { onIntent(ChatIntent.Reset) },
            onSplit = { onIntent(ChatIntent.PickTask(ChatFlow.Split)) },
        )
        is ChatMessage.Split -> SplitWidget(
            answered = message.answered,
            answer = message.answer,
            onAnswer = { onIntent(ChatIntent.SplitAnswer(it)) },
            onStart = { onIntent(ChatIntent.ApplySplit) },
            onSoften = { onIntent(ChatIntent.Soften) },
        )
        ChatMessage.OrganizeSuggestion -> OrganizeSuggestionCard(
            onApply = { onIntent(ChatIntent.Apply) },
            onSave = { onIntent(ChatIntent.Apply) },
            onEdit = { onIntent(ChatIntent.Reset) },
        )
    }
}

/** Task picker chips shown while idle (브레인덤프 / 쪼개기 / 생각 정리). */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun TaskPickerRow(onIntent: (ChatIntent) -> Unit) {
    FlowRow(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        UntangleChip(
            text = "브레인덤프",
            onClick = { onIntent(ChatIntent.PickTask(ChatFlow.Brain)) },
            style = UntangleChipStyle.Dark,
            leadingIcon = Icons.Filled.Psychology,
            iconTint = UntangleTheme.colors.noteYellow,
        )
        UntangleChip(
            text = "✂️ 쪼개기",
            onClick = { onIntent(ChatIntent.PickTask(ChatFlow.Split)) },
            style = UntangleChipStyle.Sage,
        )
        UntangleChip(
            text = "🗂️ 생각 정리",
            onClick = { onIntent(ChatIntent.PickTask(ChatFlow.Organize)) },
            style = UntangleChipStyle.Sky,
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
