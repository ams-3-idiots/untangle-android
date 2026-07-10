package com.untangle.feature.chat.presentation

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.unit.dp
import com.untangle.core.designsystem.theme.UntangleTheme
import com.untangle.feature.chat.presentation.component.ChatCardDetailSheet
import com.untangle.feature.chat.presentation.component.ChatHeader
import com.untangle.feature.chat.presentation.component.ChatInputStrip
import com.untangle.feature.chat.presentation.component.ChatMessageItem
import com.untangle.feature.chat.presentation.component.ChatStepEditSheet
import com.untangle.feature.chat.presentation.component.GreetingTurn

/**
 * Stateless AI-conversation screen (product spec v1 §4~7 · Figma 정본 [Chat] flows). The top is a
 * chat conversation, not a titled header: the greeting is the transcript's **first AI turn** (avatar
 * + bubble + inline mode chips, `GreetingTurn`, #100), followed by the scripted transcript
 * ([ChatContract.State.messages]) — each mode's result confirmation card is nested in the transcript
 * (QuickAdd fields / BrainDump rows / Split steps, with its 저장 CTA inside the card) — and the shared
 * input bar. A compact top bar keeps 처음으로 reset + close accessible (`ChatHeader`). All content is
 * mock (no real AI); only 저장/담기 persists real todos, and the Figma 정본 keeps the conversation open
 * after saving (in-conversation 저장했어요 + "더 필요한 일이 있으신가요?"), so there is no snackbar/dismiss
 * on save. Stays `internal` (vertical slice).
 *
 * Screen-only composables (bubbles, greeting turn, result cards, picker, typing indicator, CTA,
 * input strip, edit sheets) live in the sibling `presentation/component/` package (`internal`).
 * Shared atoms come from core:designsystem; the input bar is core:ui's UntangleInputBar; the
 * transcript model/reducer lives in `ChatMessage.kt`.
 */
@Composable
internal fun ChatScreen(
    state: ChatContract.State,
    onIntent: (ChatContract.Intent) -> Unit,
    modifier: Modifier = Modifier,
) {
    val listState = rememberLazyListState()
    val focusManager = LocalFocusManager.current

    // Keep the latest message (typing / result) in view as the flow advances. The greeting turn is
    // the leading LazyColumn item (index 0), so message i sits at index i+1 — scroll to
    // `messages.size` (the last message's LazyColumn index) rather than its list index.
    LaunchedEffect(state.messages.size) {
        if (state.messages.isNotEmpty()) {
            listState.animateScrollToItem(state.messages.size)
        }
    }

    // When the Split target picker card appears, drop the keyboard so the card is fully visible
    // (the schedule answer that follows is typed, so focus is only dropped for the picker phase).
    val pickerVisible = state.mode == ChatMode.Split && state.splitTarget == null
    LaunchedEffect(pickerVisible) {
        if (pickerVisible) focusManager.clearFocus()
    }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .fillMaxHeight(0.94f)
            .background(UntangleTheme.colors.background.gray)
            .imePadding(),
    ) {
        ChatHeader(
            state = state,
            onReset = { onIntent(ChatContract.Intent.Reset) },
            onClose = { onIntent(ChatContract.Intent.Close) },
        )

        LazyColumn(
            state = listState,
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f),
            contentPadding = PaddingValues(horizontal = UntangleTheme.dimens.gutter, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            // First AI turn: greeting bubble + inline mode chips (§0.2 진입 시 인사 + 칩 4개, #100).
            item { GreetingTurn(state = state, onIntent = onIntent) }
            items(count = state.messages.size) { index ->
                ChatMessageItem(message = state.messages[index], state = state, onIntent = onIntent)
            }
        }

        ChatInputStrip(state = state, onIntent = onIntent)
    }

    // Card edit sheet (§0.4 수정) — nested above the Chat overlay sheet (its own ModalBottomSheet
    // window). Split steps use the title-only [ChatStepEditSheet] (Figma 196:22139); BrainDump /
    // QuickAdd cards use the full [ChatCardDetailSheet] (title + memo + importance + estimate). Edits
    // push into state.cardDrafts and 저장 persists them.
    state.detailCardId?.let { id ->
        state.visibleCards.find { it.id == id }?.let { card ->
            val draft = state.effectiveDraft(card)
            val onUpdate: (CardDraft) -> Unit = { d ->
                onIntent(
                    ChatContract.Intent.UpdateCardDraft(
                        id = card.id,
                        title = d.title,
                        memo = d.memo,
                        importance = d.importance,
                        minutes = d.minutes,
                    ),
                )
            }
            val onDismiss = { onIntent(ChatContract.Intent.CloseCardDetail) }
            if (state.mode == ChatMode.Split) {
                ChatStepEditSheet(
                    parentTitle = state.splitTarget ?: "하위 단계",
                    card = card,
                    draft = draft,
                    onUpdate = onUpdate,
                    onDismiss = onDismiss,
                )
            } else {
                ChatCardDetailSheet(
                    card = card,
                    draft = draft,
                    onUpdate = onUpdate,
                    onDismiss = onDismiss,
                )
            }
        }
    }
}
