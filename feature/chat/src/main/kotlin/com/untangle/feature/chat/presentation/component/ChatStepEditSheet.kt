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
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.unit.dp
import com.untangle.core.designsystem.component.UntangleBottomSheet
import com.untangle.core.designsystem.component.UntangleTextField
import com.untangle.core.designsystem.theme.UntangleTheme
import com.untangle.feature.chat.R
import com.untangle.feature.chat.presentation.CardDraft
import com.untangle.feature.chat.presentation.SuggestionCard

/** 시트 로컬 드래프트는 [card] id당 1회만 시드 — 매 방출 시드하면 입력 중 텍스트를 덮어쓴다. */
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
    // 드래프트가 TextFieldValue인 이유: IME 조합 범위는 필드를 소유한 쪽이 들어야 한다.
    var titleDraft by rememberSaveable(card.id, stateSaver = TextFieldValue.Saver) {
        mutableStateOf(TextFieldValue(draft.title))
    }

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
                    onUpdate(draft.copy(title = it.text))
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
