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
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.untangle.core.designsystem.component.UntangleBottomSheet
import com.untangle.core.designsystem.component.UntangleTextField
import com.untangle.core.designsystem.theme.UntangleTheme
import com.untangle.feature.chat.R
import com.untangle.feature.chat.presentation.CardDraft
import com.untangle.feature.chat.presentation.SuggestionCard

/**
 * Split step edit sheet (Figma 196:22139 → 22557) — 정본의 **title-only** step editor
 * ([ChatCardDetailSheet]와 달리 제목만). 자체 `ModalBottomSheet` window라 Chat 오버레이 위에 nested.
 * Sheet-local draft는 [card] id당 1회 시드; [onUpdate]는 seed의 나머지 필드(memo/importance/estimate)
 * 를 보존한 whole draft를 되민다 — 하위작업 commit이 온전하도록.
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
                placeholder = stringResource(R.string.chat_step_edit_title_placeholder),
                shape = UntangleTheme.shapes.md,
                backgroundColor = colors.background.basic,
            )
        }
    }
}
