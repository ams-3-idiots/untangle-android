package com.untangle.feature.chat.presentation.component

import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.untangle.core.designsystem.component.UntangleBottomSheet
import com.untangle.core.designsystem.component.UntangleTextField
import com.untangle.core.designsystem.theme.UntangleTheme
import com.untangle.feature.chat.presentation.CardDraft
import com.untangle.feature.chat.presentation.SuggestionCard

/**
 * Split step edit sheet (Figma 196:22139 → 22557: ⋯ 수정하기 → keyboard). Matches the 정본's
 * **title-only** step editor: the parent task's title as a heading + one text field for the step
 * name — unlike [ChatCardDetailSheet] (title + memo + importance + estimate) used for BrainDump/
 * QuickAdd. Its own `ModalBottomSheet` window, so it nests above the app-owned Chat overlay sheet.
 *
 * Sheet-local draft (`rememberSaveable` keyed by [card] id) seeded from [draft]; every edit pushes
 * the whole current draft up via [onUpdate] (→ `State.cardDrafts`), preserving the seed's other
 * fields (memo/importance/estimate) so a subtask still commits sensibly.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun ChatStepEditSheet(
    parentTitle: String,
    card: SuggestionCard,
    draft: CardDraft,
    onUpdate: (CardDraft) -> Unit,
    onDismiss: () -> Unit,
) {
    val colors = UntangleTheme.colors
    var titleDraft by rememberSaveable(card.id) { mutableStateOf(draft.title) }

    UntangleBottomSheet(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Text(text = parentTitle, style = UntangleTheme.typography.title2, color = colors.label.strong)
            UntangleTextField(
                value = titleDraft,
                onValueChange = {
                    titleDraft = it
                    onUpdate(draft.copy(title = it))
                },
                modifier = Modifier
                    .fillMaxWidth()
                    .border(
                        width = UntangleTheme.dimens.hairline,
                        color = colors.primary.light,
                        shape = UntangleTheme.shapes.md,
                    ),
                placeholder = "단계 이름",
                shape = UntangleTheme.shapes.md,
                backgroundColor = colors.background.basic,
            )
        }
    }
}
