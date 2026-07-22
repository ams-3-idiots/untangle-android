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
 * [UntangleDetailSheet]: it edits title + memo + estimate for one AI-suggested [card];
 * 담기 then persists these values ([com.untangle.feature.chat.presentation.ChatViewModel] →
 * `CommittedTask`).
 *
 * The shell is a `ModalBottomSheet` (its own window), so it nests cleanly above the app-owned Chat
 * overlay sheet — no check-circle (`checked = null`), no header menu, no feature-specific `content`.
 *
 * **우선순위는 편집하지 않는다(#138)** — 우선순위 UI가 제품에서 은퇴하며 셸의 priority chip이 사라졌다.
 * 다만 AI가 준 [CardDraft.importance]는 **그대로 보존**되어 담기 시 계속 저장된다(스키마·서버 계약 불변):
 * 값을 바꾸는 UI가 없으므로 드래프트 상태로 들고 있지 않고 [draft]의 값을 그대로 되밀어 준다.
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
    var minutesDraft by rememberSaveable(card.id) { mutableStateOf(draft.minutes) }

    // importance는 편집 UI가 없어 드래프트로 들고 있지 않고 현재 값을 그대로 되민다(#138 — 저장 값 유실 금지).
    fun push() = onUpdate(CardDraft(titleDraft, memoDraft, draft.importance, minutesDraft))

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
