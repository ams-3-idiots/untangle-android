package com.untangle.feature.chat.presentation.component

import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import com.untangle.core.ui.component.UntangleDetailSheet
import com.untangle.feature.chat.presentation.CardDraft
import com.untangle.feature.chat.presentation.SuggestionCard

/**
 * The confirmation card detail sheet (§0.4 수정, #84 연장) — the corner 연필 on a "수정 카드" opens
 * this instead of inline title editing. Consumes the shared, domain-free core:ui
 * [UntangleDetailSheet]: it edits title + memo + importance + estimate for one AI-suggested [card];
 * 담기 then persists these values ([com.untangle.feature.chat.presentation.ChatViewModel] →
 * `CommittedTask`).
 *
 * The shell is a `ModalBottomSheet` (its own window), so it nests cleanly above the app-owned Chat
 * overlay sheet — no check-circle (`checked = null`), no header menu, no feature-specific `content`.
 * Importance is the shared core:common [com.untangle.core.common.model.Importance] passed straight
 * through to the domain-free sheet (#110 — the local importance↔level bridge is retired).
 *
 * Save model mirrors feature:todo's edit sheet: sheet-local drafts (`rememberSaveable` keyed by
 * [card] id) seeded from [draft], and every field change pushes the whole current draft up via
 * [onUpdate] (→ `State.cardDrafts`). Seeding runs once per card id, so a state re-emission never
 * clobbers in-progress typing.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun ChatCardDetailSheet(
    card: SuggestionCard,
    draft: CardDraft,
    onUpdate: (CardDraft) -> Unit,
    onDismiss: () -> Unit,
) {
    var titleDraft by rememberSaveable(card.id) { mutableStateOf(draft.title) }
    var memoDraft by rememberSaveable(card.id) { mutableStateOf(draft.memo) }
    var importanceDraft by rememberSaveable(card.id) { mutableStateOf(draft.importance) }
    var minutesDraft by rememberSaveable(card.id) { mutableStateOf(draft.minutes) }

    fun push() = onUpdate(CardDraft(titleDraft, memoDraft, importanceDraft, minutesDraft))

    UntangleDetailSheet(
        onDismissRequest = onDismiss,
        title = titleDraft,
        onTitleChange = {
            titleDraft = it
            push()
        },
        memo = memoDraft,
        onMemoChange = {
            memoDraft = it
            push()
        },
        priority = importanceDraft,
        onPriorityChange = {
            importanceDraft = it
            push()
        },
        minutes = minutesDraft,
        onMinutesChange = {
            minutesDraft = it
            push()
        },
        checked = null,
        onToggleChecked = null,
        headerMenu = null,
    )
}
