package com.untangle.feature.chat.presentation.component

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import com.untangle.core.designsystem.theme.UntangleTheme
import com.untangle.core.ui.component.UntangleInputBar
import com.untangle.feature.chat.presentation.ChatContract
import com.untangle.feature.chat.presentation.ChatEntry
import com.untangle.feature.chat.presentation.ChatMode

/* --------------------------------------------------------------------------------------
 * Input strip — core:ui UntangleInputBar wrapped in a white strip with a top hairline.
 * ------------------------------------------------------------------------------------ */

@Composable
internal fun ChatInputStrip(
    state: ChatContract.State,
    onIntent: (ChatContract.Intent) -> Unit,
) {
    val colors = UntangleTheme.colors
    val hairline = UntangleTheme.dimens.hairline
    UntangleInputBar(
        onSend = { onIntent(ChatContract.Intent.Send(it)) },
        placeholder = placeholderFor(state),
        // 자유 입력이 무의미한 단계에선 필드를 닫는다 — 입력해도 반응 없는 커서는 "고장난 화면"으로
        // 읽히고, 왜 못 쓰는지는 placeholder가 말한다.
        enabled = state.inputEnabled,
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
            .padding(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 14.dp),
    )
}

/**
 * Split 질문 턴의 응답 선택지 — transcript가 아니라 입력 스트립 **위 고정 패널**에 그린다(액션
 * 표면이라 키보드 노출과 무관하게 보여야 한다 — 렌더 가드는 ChatScreen). 탭 = 즉시 전송이라
 * pressed 하이라이트는 순간 피드백일 뿐 선택 상태가 아니다. 자유 입력은 그대로 병행된다.
 */
@Composable
internal fun SplitOptionsPanel(
    options: List<String>,
    onSelect: (String) -> Unit,
) {
    Column(
        verticalArrangement = Arrangement.spacedBy(12.dp),
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = UntangleTheme.dimens.gutter)
            .padding(top = 8.dp, bottom = 8.dp),
    ) {
        options.forEach { option ->
            SplitOptionButton(label = option, onClick = { onSelect(option) })
        }
    }
}

@Composable
private fun SplitOptionButton(
    label: String,
    onClick: () -> Unit,
) {
    val colors = UntangleTheme.colors
    val shape = UntangleTheme.shapes.pill
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    Box(
        contentAlignment = Alignment.CenterStart,
        modifier = Modifier
            .fillMaxWidth()
            .height(56.dp)
            .clip(shape)
            .background(if (pressed) colors.background.lightViolet else colors.background.basic)
            .border(
                width = UntangleTheme.dimens.hairline,
                color = if (pressed) colors.primary.normal else colors.primary.light,
                shape = shape,
            )
            .clickable(
                interactionSource = interaction,
                indication = null,
                role = Role.Button,
                onClick = onClick,
            )
            .padding(horizontal = UntangleTheme.dimens.gutter),
    ) {
        Text(
            text = label,
            style = UntangleTheme.typography.label1,
            color = colors.primary.normal,
        )
    }
}

private fun placeholderFor(state: ChatContract.State): String = when {
    state.entry == ChatEntry.AllDone -> "오늘은 여기까지예요"
    state.mode == ChatMode.Split && state.splitTarget == null && state.pickTargets.isNotEmpty() ->
        "위에서 쪼갤 일을 골라주세요"

    // BD 저장 후 쪼개기 질문 단계: 진행은 선택 카드로 — 온보딩 자유 입력은 no-op이라 placeholder가
    // 이유를 안내한다(일반 챗도 동일 카피, 새 BD 입력 자체는 허용).
    state.committed && state.mode == ChatMode.BrainDump && state.savedTasks.isNotEmpty() ->
        "쪼갤 일을 위에서 선택해주세요"
    state.committed -> "무엇이든 편하게 적어보세요…"
    state.mode == ChatMode.Split && state.splitTarget == null -> "쪼개고 싶은 일을 입력해주세요"
    state.mode == ChatMode.Split -> "답변을 입력하거나 위에서 선택해주세요"
    state.mode == ChatMode.QuickAdd -> "해야 할 일이 무엇인가요?"
    state.mode == ChatMode.BrainDump -> "해야 할 일이 무엇인가요?"
    state.mode == ChatMode.WhatNow -> "지금 상황을 편하게 말해주세요…"
    else -> "무엇이든 편하게 적어보세요…"
}
