package com.untangle.feature.chat.presentation

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.filled.BookmarkAdd
import androidx.compose.material.icons.filled.ContentCut
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.untangle.core.designsystem.component.UntangleCard
import com.untangle.core.designsystem.component.UntangleChip
import com.untangle.core.designsystem.component.UntangleChipStyle
import com.untangle.core.designsystem.component.UntanglePillButton
import com.untangle.core.designsystem.component.UntanglePillButtonStyle
import com.untangle.core.designsystem.theme.UntangleTheme

/* --------------------------------------------------------------------------------------
 * Small building blocks
 * ------------------------------------------------------------------------------------ */

/** Dashed rounded border (used by the "생각 · 그대로 둘게요" tile). */
private fun Modifier.dashedBorder(color: Color, radius: Dp, width: Dp = 1.dp): Modifier = drawBehind {
    drawRoundRect(
        color = color,
        cornerRadius = CornerRadius(radius.toPx()),
        style = Stroke(width = width.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(9f, 7f))),
    )
}

/** Muted section caption inside a result card. */
@Composable
private fun SectionLabel(text: String) {
    Text(
        text = text,
        style = UntangleTheme.typography.labelSmall,
        color = UntangleTheme.colors.inkSoft,
        fontWeight = FontWeight.Bold,
    )
}

/** Row of flow action buttons (wraps content, left-aligned, 8dp gap). */
@Composable
private fun ActionRow(content: @Composable () -> Unit) {
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) { content() }
}

/* --------------------------------------------------------------------------------------
 * Brain dump result — 걱정 / 생각 / 할 일 three-part card
 * ------------------------------------------------------------------------------------ */

@Composable
internal fun BrainResultCard(
    onApply: () -> Unit,
    onSave: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = UntangleTheme.colors
    UntangleCard(modifier = modifier.fillMaxWidth()) {
        Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
            // 걱정 → 할 일로 변환
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                SectionLabel("걱정 → 할 일로 바꿨어요")
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(11.dp))
                        .background(colors.paper)
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(
                            text = "뭐부터 해야 할지 모르겠어요",
                            style = UntangleTheme.typography.bodySmall,
                            color = colors.inkSoft,
                            textDecoration = TextDecoration.LineThrough,
                        )
                        Text(
                            text = "→ 포트폴리오 화면 하나만 30분 손보기",
                            style = UntangleTheme.typography.bodySmall,
                            color = colors.ink,
                            fontWeight = FontWeight.Bold,
                        )
                    }
                }
            }

            // 생각 · 그대로 둘게요 (dashed)
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                SectionLabel("생각 · 그대로 둘게요 💭")
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .dashedBorder(colors.borderStrong, radius = 11.dp)
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                ) {
                    Text(
                        text = "머리가 터질 것 같은 기분 — 지금은 그냥 느껴도 괜찮아요.",
                        style = UntangleTheme.typography.bodySmall,
                        color = colors.inkSoft,
                    )
                }
            }

            // 할 일
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                SectionLabel("할 일 ✅")
                listOf("이력서에 최신 경력 추가하기", "자기소개서 초안 쓰기").forEach { task ->
                    TaskTile(task)
                }
            }

            ActionRow {
                UntanglePillButton(text = "오늘에 올리기", onClick = onApply, style = UntanglePillButtonStyle.Sage)
                UntanglePillButton(
                    text = "정리함에 저장",
                    onClick = onSave,
                    style = UntanglePillButtonStyle.Lavender,
                    leadingIcon = Icons.Filled.BookmarkAdd,
                )
            }
        }
    }
}

@Composable
private fun TaskTile(text: String) {
    val colors = UntangleTheme.colors
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(11.dp))
            .background(colors.sageTint)
            .padding(horizontal = 12.dp, vertical = 10.dp),
    ) {
        Text(
            text = text,
            style = UntangleTheme.typography.bodySmall,
            color = colors.sageDeep,
            fontWeight = FontWeight.Bold,
        )
    }
}

/* --------------------------------------------------------------------------------------
 * Specify — one-line summary card
 * ------------------------------------------------------------------------------------ */

@Composable
internal fun SpecifySummaryCard(
    onApply: () -> Unit,
    onEdit: () -> Unit,
    onSplit: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = UntangleTheme.colors
    UntangleCard(modifier = modifier.fillMaxWidth()) {
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            SectionLabel("한 줄로 정리하면")
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(11.dp))
                    .background(colors.paper)
                    .padding(horizontal = 12.dp, vertical = 12.dp),
            ) {
                Text(
                    text = "이번 주말까지, 프로젝트 3개를 먼저 보여주는 포트폴리오 만들기",
                    style = UntangleTheme.typography.titleSmall,
                    color = colors.ink,
                    fontWeight = FontWeight.Bold,
                )
            }
            ActionRow {
                UntanglePillButton(text = "이대로 적용", onClick = onApply, style = UntanglePillButtonStyle.Sage)
                UntanglePillButton(text = "수정", onClick = onEdit, style = UntanglePillButtonStyle.Neutral)
                UntangleChip(
                    text = "쪼개기",
                    onClick = onSplit,
                    style = UntangleChipStyle.Sage,
                    leadingIcon = Icons.Filled.ContentCut,
                )
            }
        }
    }
}

/* --------------------------------------------------------------------------------------
 * Split — first-step emphasis + follow-up steps
 * ------------------------------------------------------------------------------------ */

@Composable
internal fun SplitWidget(
    answered: Boolean,
    answer: String?,
    onAnswer: (String) -> Unit,
    onStart: () -> Unit,
    onSoften: () -> Unit,
    modifier: Modifier = Modifier,
) {
    if (!answered) {
        Column(
            modifier = modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            SPLIT_ANSWERS.forEach { option ->
                UntangleChip(
                    text = option,
                    onClick = { onAnswer(option) },
                    style = UntangleChipStyle.Sage,
                )
            }
        }
        return
    }

    val colors = UntangleTheme.colors
    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        answer?.let { UserMessage(it) }
        AiMessage("좋아요. 딱 하나, 지금 할 수 있는 첫 단계부터 시작해요.")

        // 지금 첫 단계 emphasis card
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(13.dp))
                .background(colors.sageTint)
                .border(1.5.dp, colors.sage, RoundedCornerShape(13.dp))
                .padding(14.dp),
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Box(
                    modifier = Modifier
                        .clip(UntangleTheme.shapes.pill)
                        .background(colors.sage)
                        .padding(horizontal = 10.dp, vertical = 4.dp),
                ) {
                    Text(
                        text = "지금 첫 단계",
                        style = UntangleTheme.typography.labelSmall,
                        color = colors.white,
                        fontWeight = FontWeight.Bold,
                    )
                }
                Text(
                    text = "메모장을 열고 보여주고 싶은 프로젝트 3개 이름만 적기",
                    style = UntangleTheme.typography.titleSmall,
                    color = colors.ink,
                    fontWeight = FontWeight.Bold,
                )
            }
        }

        // 후속 단계 (muted, numbered)
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            SectionLabel("그 다음엔 천천히")
            FollowUpStep(1, "각 프로젝트에서 자랑하고 싶은 화면 1개 고르기")
            FollowUpStep(2, "소개 문장 한 줄씩 쓰기")
        }

        ActionRow {
            UntanglePillButton(text = "첫 단계만 시작", onClick = onStart, style = UntanglePillButtonStyle.Sage)
            UntanglePillButton(text = "더 가볍게", onClick = onSoften, style = UntanglePillButtonStyle.Neutral)
        }
    }
}

@Composable
private fun FollowUpStep(number: Int, text: String) {
    val colors = UntangleTheme.colors
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(11.dp))
            .background(colors.paper)
            .padding(horizontal = 12.dp, vertical = 10.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = "$number",
            style = UntangleTheme.typography.labelMedium,
            color = colors.inkSoft,
            fontWeight = FontWeight.Bold,
        )
        Text(
            text = text,
            style = UntangleTheme.typography.bodySmall,
            color = colors.inkSoft,
        )
    }
}

/* --------------------------------------------------------------------------------------
 * Organize — priority reassignment suggestions
 * ------------------------------------------------------------------------------------ */

@Composable
internal fun OrganizeSuggestionCard(
    onApply: () -> Unit,
    onSave: () -> Unit,
    onEdit: () -> Unit,
    modifier: Modifier = Modifier,
) {
    UntangleCard(modifier = modifier.fillMaxWidth()) {
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            SectionLabel("이렇게 옮겨봤어요")
            ReassignRow("자기소개서 초안 쓰기", "중요", "지금 가장 중요")
            ReassignRow("방 정리해야지", "언젠가 · 가벼움", "여유 될 때")
            ActionRow {
                UntanglePillButton(text = "이대로 적용", onClick = onApply, style = UntanglePillButtonStyle.Sage)
                UntanglePillButton(
                    text = "정리함에 저장",
                    onClick = onSave,
                    style = UntanglePillButtonStyle.Lavender,
                    leadingIcon = Icons.Filled.BookmarkAdd,
                )
                UntanglePillButton(text = "수정", onClick = onEdit, style = UntanglePillButtonStyle.Neutral)
            }
        }
    }
}

@Composable
private fun ReassignRow(title: String, from: String, to: String) {
    val colors = UntangleTheme.colors
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(11.dp))
            .background(colors.paper)
            .padding(horizontal = 12.dp, vertical = 10.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = title,
            style = UntangleTheme.typography.bodySmall,
            color = colors.ink,
            fontWeight = FontWeight.Bold,
            modifier = Modifier.padding(end = 4.dp),
        )
        Text(text = from, style = UntangleTheme.typography.labelSmall, color = colors.inkSoft)
        Icon(
            imageVector = Icons.AutoMirrored.Filled.ArrowForward,
            contentDescription = "→",
            tint = colors.sageDeep,
            modifier = Modifier.size(14.dp),
        )
        Text(text = to, style = UntangleTheme.typography.labelSmall, color = colors.sageDeep, fontWeight = FontWeight.Bold)
    }
}
