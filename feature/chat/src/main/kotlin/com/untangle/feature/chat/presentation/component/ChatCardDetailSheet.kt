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
 * 확정 카드의 상세 편집 시트(core:ui [UntangleDetailSheet] — 제목·메모·예상시간; 자체 window라 Chat
 * 오버레이 위에 nested). 우선순위는 편집 UI가 없다 — AI가 준 [CardDraft.importance]는 드래프트로
 * 들지 않고 [draft] 값을 그대로 되밀어 담기 시 유실을 막는다. 시트 로컬 드래프트는 [card] id당
 * 1회만 시드 — 매 방출 시드하면 state 재방출이 입력 중 텍스트를 덮어쓴다.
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
