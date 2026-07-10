package com.untangle.feature.chat.presentation.component

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.key
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.untangle.core.designsystem.component.UntangleBadge
import com.untangle.core.designsystem.component.UntangleButton
import com.untangle.core.designsystem.component.UntangleButtonRole
import com.untangle.core.designsystem.component.UntangleButtonSize
import com.untangle.core.designsystem.component.UntangleButtonStyle
import com.untangle.core.designsystem.component.UntangleCard
import com.untangle.core.designsystem.component.UntangleCheckbox
import com.untangle.core.designsystem.component.UntangleCheckboxShape
import com.untangle.core.designsystem.component.UntangleIconButton
import com.untangle.core.designsystem.component.UntangleIconButtonShape
import com.untangle.core.designsystem.component.UntangleIconButtonStyle
import com.untangle.core.designsystem.icon.UntangleIcons
import com.untangle.core.designsystem.theme.UntangleTheme
import com.untangle.feature.chat.presentation.ChatContract
import com.untangle.feature.chat.presentation.ChatMode
import com.untangle.feature.chat.presentation.SuggestionCard
import com.untangle.feature.chat.presentation.estimateLabel
import com.untangle.feature.chat.presentation.whatNowRecommendation

/* --------------------------------------------------------------------------------------
 * Common confirmation UI (§0.4 확정 UI) + WhatNow (§7) result cards — screen-only composables
 * for the Chat overlay (presentation/component, TEA-296 · #75). Dispatched from ChatMessageItem.
 * ------------------------------------------------------------------------------------ */

/** The suggestion cards, each a "수정 카드" (check + title + a 연필 that opens the detail sheet). */
@Composable
internal fun ConfirmationList(
    state: ChatContract.State,
    onIntent: (ChatContract.Intent) -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        state.visibleCards.forEach { card ->
            key(card.id) {
                val draft = state.effectiveDraft(card)
                ConfirmationCard(
                    card = card,
                    title = draft.title,
                    estimateMinutes = draft.minutes,
                    checked = state.isChecked(card.id),
                    // Split (쪼개기 생성 후 최종 반영) cards use the Box checkbox (Btn/Checkbox_b);
                    // every other mode keeps the default round check.
                    boxCheckbox = state.mode == ChatMode.Split,
                    onToggle = { onIntent(ChatContract.Intent.ToggleCard(card.id)) },
                    onOpenDetail = { onIntent(ChatContract.Intent.OpenCardDetail(card.id)) },
                )
            }
        }
    }
}

/**
 * One AI suggestion card as a "수정 카드" (§0.4 확정 UI, #84 연장): a round check toggle + the
 * [title] column + a corner [UntangleIconButton] (연필) that opens the detail sheet ([onOpenDetail]
 * → [ChatContract.Intent.OpenCardDetail], rendered by `ChatScreen`). Inline title editing is gone —
 * title/memo/importance/estimate are now all edited in the shared [UntangleDetailSheet], and the
 * committed values live in `state.cardDrafts`. The "N단계 · 예상 M분" meta below reflects the
 * draft's [estimateMinutes]. Title/estimate only (§0.5, no date). Unchecking a card is how it is
 * left out of 담기.
 */
@Composable
internal fun ConfirmationCard(
    card: SuggestionCard,
    title: String,
    estimateMinutes: Int?,
    checked: Boolean,
    boxCheckbox: Boolean,
    onToggle: () -> Unit,
    onOpenDetail: () -> Unit,
) {
    val colors = UntangleTheme.colors
    val meta = listOfNotNull(
        card.order?.let { "${it}단계" },
        estimateLabel(estimateMinutes),
    ).joinToString(" · ")

    UntangleCard(modifier = Modifier.fillMaxWidth()) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(UntangleTheme.dimens.space3),
        ) {
            UntangleCheckbox(
                checked = checked,
                onToggle = onToggle,
                shape = if (boxCheckbox) UntangleCheckboxShape.Box else UntangleCheckboxShape.Circle,
            )
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                Text(
                    text = title,
                    style = UntangleTheme.typography.subtitle1,
                    color = colors.label.strong,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                if (meta.isNotEmpty()) {
                    Text(text = meta, style = UntangleTheme.typography.caption1, color = colors.label.neutral)
                }
            }
            UntangleIconButton(
                icon = UntangleIcons.Pen,
                onClick = onOpenDetail,
                contentDescription = "상세 수정",
                style = UntangleIconButtonStyle.Neutral,
                shape = UntangleIconButtonShape.Box,
            )
        }
    }
}

/**
 * The pinned 담기 CTA footer (§0.4 확정 원칙). Full-width primary button with the checked count.
 * Always enabled — a 0-card tap is caught by the screen's re-confirm dialog (담을 항목이 없어요),
 * so the button never dead-ends silently. The caption states the 담기 semantics (unchecked cards
 * are simply not saved).
 */
@Composable
internal fun CommitBar(count: Int, onCommit: () -> Unit) {
    val colors = UntangleTheme.colors
    val hairline = UntangleTheme.dimens.hairline
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(colors.background.basic)
            .drawBehind {
                drawLine(
                    color = colors.border,
                    start = Offset(0f, 0f),
                    end = Offset(size.width, 0f),
                    strokeWidth = hairline.toPx(),
                )
            }
            .padding(horizontal = UntangleTheme.dimens.gutter, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        UntangleButton(
            text = "담기 ($count)",
            onClick = onCommit,
            modifier = Modifier.fillMaxWidth(),
            style = UntangleButtonStyle.Solid,
            role = UntangleButtonRole.Primary,
            size = UntangleButtonSize.Large,
            leadingIcon = UntangleIcons.Check,
        )
        Text(
            text = "체크한 항목만 할 일에 담겨요 · 나머지는 저장되지 않아요",
            style = UntangleTheme.typography.caption2,
            color = colors.label.neutral,
            textAlign = TextAlign.Center,
            modifier = Modifier.fillMaxWidth(),
        )
    }
}

/* --------------------------------------------------------------------------------------
 * WhatNow (§7) — one pick + reason + 수락 / 다른 제안
 * ------------------------------------------------------------------------------------ */

@Composable
internal fun WhatNowPickCard(
    state: ChatContract.State,
    onIntent: (ChatContract.Intent) -> Unit,
) {
    val colors = UntangleTheme.colors
    val pick = whatNowRecommendation(state.cvRejectedFirst)

    UntangleCard(modifier = Modifier.fillMaxWidth()) {
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            UntangleBadge(text = "지금 이거 하나")
            Text(
                text = pick.taskTitle,
                style = UntangleTheme.typography.title3,
                color = colors.label.strong,
            )
            SoftTile(label = "이유", value = pick.reason, emphasised = false)
            pick.firstStep?.let { SoftTile(label = "첫 단계", value = it, emphasised = true) }

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                UntangleButton(
                    text = "수락",
                    onClick = { onIntent(ChatContract.Intent.AcceptPick) },
                    style = UntangleButtonStyle.Solid,
                    role = UntangleButtonRole.Primary,
                    size = UntangleButtonSize.Large,
                    leadingIcon = UntangleIcons.Check,
                )
                if (!state.cvRejectedFirst) {
                    UntangleButton(
                        text = "다른 제안",
                        onClick = { onIntent(ChatContract.Intent.RequestAnotherPick) },
                        style = UntangleButtonStyle.Solid,
                        role = UntangleButtonRole.Assistive,
                        size = UntangleButtonSize.Large,
                    )
                }
            }
        }
    }
}

/** A soft rounded tile with a muted label + value (WhatNow reason / first step). */
@Composable
internal fun SoftTile(label: String, value: String, emphasised: Boolean) {
    val colors = UntangleTheme.colors
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(UntangleTheme.shapes.md)
            .background(if (emphasised) colors.primary.lighter else colors.background.gray)
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        Text(
            text = label,
            style = UntangleTheme.typography.caption2,
            color = if (emphasised) colors.primary.dark else colors.label.neutral,
            fontWeight = FontWeight.Bold,
        )
        Text(
            text = value,
            style = UntangleTheme.typography.body3,
            color = if (emphasised) colors.primary.dark else colors.label.strong,
            fontWeight = if (emphasised) FontWeight.Bold else FontWeight.Normal,
        )
    }
}
