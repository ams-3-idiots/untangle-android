package com.untangle.feature.onboarding.presentation.component

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.untangle.core.designsystem.component.UntangleCard
import com.untangle.core.designsystem.component.UntangleCheckbox
import com.untangle.core.designsystem.component.UntangleCheckboxShape
import com.untangle.core.designsystem.component.pressScaleClickable
import com.untangle.core.designsystem.theme.UntangleTheme
import com.untangle.core.ui.component.estimateLabel
import com.untangle.feature.onboarding.R
import com.untangle.feature.onboarding.domain.model.Subtask
import com.untangle.feature.onboarding.presentation.contract.state.MessageUiState

/** 저장하면 체크 토글도 닫힌다 — 이미 반영된 목록을 다시 고르게 두면 무엇을 저장했는지가 스크롤백에서 사라진다. */
@Composable
internal fun DumpCardView(
    card: MessageUiState.DumpCard,
    onToggle: (String) -> Unit,
    onSave: () -> Unit,
) {
    val colors = UntangleTheme.colors
    val checkedCount = card.items.count { it.id in card.checked }
    UntangleCard(
        modifier = Modifier.fillMaxWidth(),
        shape = UntangleTheme.shapes.sm,
        contentPadding = PaddingValues(16.dp),
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(UntangleTheme.dimens.space1)) {
            card.items.forEach { item ->
                key(item.id) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .rowToggleClickable(enabled = !card.saved, onClick = { onToggle(item.id) })
                            .heightIn(min = RowMinTouchTarget)
                            .padding(vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        UntangleCheckbox(
                            checked = item.id in card.checked,
                            onToggle = { if (!card.saved) onToggle(item.id) },
                            size = 22.dp,
                            shape = UntangleCheckboxShape.Box,
                        )
                        Text(
                            text = item.title,
                            style = UntangleTheme.typography.body3,
                            color = colors.label.normal,
                            modifier = Modifier.weight(1f),
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                        item.estimatedMinutes?.let { minutes ->
                            Text(
                                text = estimateLabel(minutes),
                                style = UntangleTheme.typography.body3,
                                color = colors.label.neutral,
                                maxLines = 1,
                                softWrap = false,
                            )
                        }
                    }
                }
            }
        }
        CardSaveButton(
            text = when {
                card.saved -> stringResource(R.string.onboarding_card_saved)
                checkedCount > 0 -> stringResource(R.string.onboarding_cta_save_count, checkedCount)
                else -> stringResource(R.string.onboarding_dump_card_save_empty)
            },
            onClick = onSave,
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = UntangleTheme.dimens.space2),
            enabled = !card.saved && checkedCount > 0,
        )
    }
}

@Composable
internal fun SplitCardView(
    card: MessageUiState.SplitCard,
    onSave: () -> Unit,
) {
    val colors = UntangleTheme.colors
    UntangleCard(
        modifier = Modifier.fillMaxWidth(),
        shape = UntangleTheme.shapes.sm,
        contentPadding = PaddingValues(16.dp),
    ) {
        Text(
            text = card.parent.title,
            style = UntangleTheme.typography.subtitle1,
            color = colors.label.normal,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier
                .fillMaxWidth()
                .padding(bottom = UntangleTheme.dimens.space3),
        )
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(UntangleTheme.dimens.hairline)
                .background(colors.line.light),
        )
        Column(
            verticalArrangement = Arrangement.spacedBy(UntangleTheme.dimens.space1),
            modifier = Modifier.padding(top = UntangleTheme.dimens.space3),
        ) {
            card.parent.subtasks.forEach { subtask ->
                key(subtask.id) { SubtaskRow(subtask) }
            }
        }
        CardSaveButton(
            text = if (card.saved) {
                stringResource(R.string.onboarding_card_saved)
            } else {
                stringResource(R.string.onboarding_split_card_save)
            },
            onClick = onSave,
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = UntangleTheme.dimens.space3),
            enabled = !card.saved,
        )
    }
}

@Composable
private fun SubtaskRow(subtask: Subtask) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = RowMinTouchTarget)
            .padding(vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(UntangleTheme.dimens.space3),
    ) {
        Box(
            modifier = Modifier.size(20.dp),
            contentAlignment = Alignment.Center,
        ) {
            Box(
                modifier = Modifier
                    .size(4.dp)
                    .clip(CircleShape)
                    .background(UntangleTheme.colors.label.alternative),
            )
        }
        Text(
            text = subtask.title,
            style = UntangleTheme.typography.body3,
            color = UntangleTheme.colors.label.normal,
            modifier = Modifier.weight(1f),
        )
    }
}

@Composable
internal fun HomeCtaButton(onClick: () -> Unit) {
    AiAttachmentRow {
        CardSaveButton(
            text = stringResource(R.string.onboarding_cta_home),
            onClick = onClick,
            modifier = Modifier.fillMaxWidth(),
        )
    }
}

/** 체크 24 + 세로 패딩 12 = 36dp라 손끝 크기에 못 미친다. */
private val RowMinTouchTarget = 44.dp

/** `pressScale`은 raw pointerInput이라 TalkBack이 활성화할 수 없다 — 클릭 시맨틱이 붙는 `clickable`을 쓴다. */
@Composable
private fun Modifier.rowToggleClickable(enabled: Boolean, onClick: () -> Unit): Modifier {
    val interaction = remember { MutableInteractionSource() }
    return clickable(
        interactionSource = interaction,
        indication = null,
        enabled = enabled,
        role = Role.Checkbox,
        onClick = onClick,
    )
}

/** 비활성은 연회색 위 회색 글자다 — 흰 글자면 라벨이 배경에 묻혀 왜 못 누르는지가 안 읽힌다. */
@Composable
private fun CardSaveButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) {
    val colors = UntangleTheme.colors
    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .clip(UntangleTheme.shapes.sm)
            .background(if (enabled) colors.primary.normal else colors.background.darkgray)
            .pressScaleClickable(onClick = onClick, enabled = enabled)
            .padding(horizontal = 16.dp, vertical = 10.dp),
    ) {
        Text(
            text = text,
            style = UntangleTheme.typography.label2,
            color = if (enabled) colors.staticWhite else colors.label.alternative,
        )
    }
}
