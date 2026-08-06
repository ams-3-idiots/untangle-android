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
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import com.untangle.core.designsystem.theme.UntangleTheme
import com.untangle.core.ui.component.UntangleInputBar
import com.untangle.feature.chat.presentation.ChatContract
import com.untangle.feature.chat.presentation.ChatEntry
import com.untangle.feature.chat.presentation.ChatMode

/*
 * 스트립에는 배경·상단 hairline을 두지 않는다 — 그 블록이 바로 위의 AI 고지까지 감싸 "고지가
 * 입력바에 묶여 있다"로 읽힌다. 흰 표면은 입력바 pill만 소유한다.
 */

@Composable
internal fun ChatInputStrip(
    state: ChatContract.State,
    onIntent: (ChatContract.Intent) -> Unit,
) {
    UntangleInputBar(
        onSend = { onIntent(ChatContract.Intent.Send(it)) },
        placeholder = placeholderFor(state),
        enabled = state.inputEnabled,
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 14.dp),
    )
}

/**
 * Split 질문 턴의 응답 선택지 — 액션 표면이라 키보드가 올라와 있어도 보여야 한다(렌더 가드는
 * ChatScreen). 탭 = 즉시 전송이라 pressed는 순간 피드백일 뿐 선택 상태가 아니다.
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
            .padding(top = UntangleTheme.dimens.space5, bottom = 8.dp),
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
            color = colors.label.strong,
        )
    }
}

private fun placeholderFor(state: ChatContract.State): String = when {
    state.entry == ChatEntry.AllDone -> "오늘은 여기까지예요"
    state.mode == ChatMode.Split && state.splitTarget == null && state.pickTargets.isNotEmpty() ->
        "위에서 쪼갤 일을 골라주세요"

    // 온보딩 분기는 아래 Split 분기보다 먼저 와야 한다 — 순서가 뒤집히면 "오늘 꼭 끝내고 싶은
    // 일"을 물어놓고 입력바가 "쪼개고 싶은 일"을 요구한다.
    state.onboarding && state.committed -> "홈으로 가서 시작해볼까요?"
    state.onboarding && state.mode == ChatMode.Split && state.splitTarget == null ->
        "오늘 꼭 끝내고 싶은 일을 적어주세요"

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
