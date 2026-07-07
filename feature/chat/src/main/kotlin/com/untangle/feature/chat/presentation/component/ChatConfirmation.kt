package com.untangle.feature.chat.presentation.component

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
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
import com.untangle.core.designsystem.component.UntangleTextField
import com.untangle.core.designsystem.theme.UntangleTheme
import com.untangle.feature.chat.presentation.ChatContract
import com.untangle.feature.chat.presentation.SuggestionCard
import com.untangle.feature.chat.presentation.estimateLabel
import com.untangle.feature.chat.presentation.whatNowRecommendation

/* --------------------------------------------------------------------------------------
 * Common confirmation UI (§0.4 확정 UI) + WhatNow (§7) result cards — screen-only composables
 * for the Chat overlay (presentation/component, TEA-296 · #75). Dispatched from ChatMessageItem.
 * ------------------------------------------------------------------------------------ */

/** The suggestion cards still in play, each with check/수정/제외. */
@Composable
internal fun ConfirmationList(
    state: ChatContract.State,
    onIntent: (ChatContract.Intent) -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        state.visibleCards.forEach { card ->
            key(card.id) {
                ConfirmationCard(
                    card = card,
                    checked = state.isChecked(card.id),
                    onToggle = { onIntent(ChatContract.Intent.ToggleCard(card.id)) },
                    onExclude = { onIntent(ChatContract.Intent.ExcludeCard(card.id)) },
                )
            }
        }
    }
}

/**
 * One AI suggestion card: round check toggle + title + "N단계 · 예상 M분" meta, with 수정
 * (inline cosmetic rename — mock, §0.4 수정은 mock 수준) and 제외 (removes the card → 보관함
 * concept, distinct from unchecking — §0.4-2) actions. Title/estimate only (§0.5, no date).
 */
@Composable
internal fun ConfirmationCard(
    card: SuggestionCard,
    checked: Boolean,
    onToggle: () -> Unit,
    onExclude: () -> Unit,
) {
    val colors = UntangleTheme.colors
    // Inline-edit draft is ephemeral UI-local state (cosmetic mock — 담기 just dismisses).
    var editing by rememberSaveable { mutableStateOf(false) }
    var draft by rememberSaveable { mutableStateOf(card.title) }

    val meta = listOfNotNull(
        card.order?.let { "${it}단계" },
        estimateLabel(card.estimateMinutes),
    ).joinToString(" · ")

    UntangleCard(modifier = Modifier.fillMaxWidth()) {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(UntangleTheme.dimens.space3),
            ) {
                UntangleCheckbox(checked = checked, onToggle = onToggle)
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    if (editing) {
                        UntangleTextField(
                            value = draft,
                            onValueChange = { draft = it },
                            placeholder = "제목 수정",
                        )
                    } else {
                        Text(
                            text = draft,
                            style = UntangleTheme.typography.subtitle1,
                            color = colors.ink,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    if (meta.isNotEmpty()) {
                        Text(text = meta, style = UntangleTheme.typography.caption1, color = colors.inkSoft)
                    }
                }
            }

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                UntangleButton(
                    text = if (editing) "완료" else "수정",
                    onClick = { editing = !editing },
                    style = UntangleButtonStyle.Text,
                    role = UntangleButtonRole.Assistive,
                    size = UntangleButtonSize.Small,
                    leadingIcon = Icons.Filled.Edit,
                )
                UntangleButton(
                    text = "제외",
                    onClick = onExclude,
                    style = UntangleButtonStyle.Text,
                    role = UntangleButtonRole.Assistive,
                    size = UntangleButtonSize.Small,
                    leadingIcon = Icons.Filled.Close,
                )
            }
        }
    }
}

/**
 * The pinned 담기 CTA footer (§0.4 확정 원칙). Full-width primary button with the checked
 * count + a caption clarifying the 담기 / 보관함 semantics (replaces the wireframe's
 * "자동 추가" caption, which contradicts the 확정 원칙).
 */
@Composable
internal fun CommitBar(count: Int, onCommit: () -> Unit) {
    val colors = UntangleTheme.colors
    val hairline = UntangleTheme.dimens.hairline
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(colors.white)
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
            leadingIcon = Icons.Filled.Check,
            enabled = count > 0,
        )
        Text(
            text = "체크한 항목이 리스트에 담겨요 · 제외한 항목은 보관함에 보관돼요 (유실 없음)",
            style = UntangleTheme.typography.caption2,
            color = colors.inkSoft,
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
                color = colors.ink,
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
                    leadingIcon = Icons.Filled.Check,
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
            .background(if (emphasised) colors.primaryTint else colors.paper)
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        Text(
            text = label,
            style = UntangleTheme.typography.caption2,
            color = if (emphasised) colors.primaryDeep else colors.inkSoft,
            fontWeight = FontWeight.Bold,
        )
        Text(
            text = value,
            style = UntangleTheme.typography.body3,
            color = if (emphasised) colors.primaryDeep else colors.ink,
            fontWeight = if (emphasised) FontWeight.Bold else FontWeight.Normal,
        )
    }
}
