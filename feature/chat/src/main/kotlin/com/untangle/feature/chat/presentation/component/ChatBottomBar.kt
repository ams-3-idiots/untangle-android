package com.untangle.feature.chat.presentation.component

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.unit.dp
import com.untangle.core.designsystem.theme.UntangleTheme
import com.untangle.core.ui.component.UntangleInputBar
import com.untangle.feature.chat.presentation.ChatContract
import com.untangle.feature.chat.presentation.ChatEntry
import com.untangle.feature.chat.presentation.ChatMode

/* --------------------------------------------------------------------------------------
 * Input strip (core:ui UntangleInputBar wrapped in a white strip with a top hairline).
 * Screen-only composable for the Chat overlay (presentation/component, TEA-296 · #75).
 *
 * The Split task-to-split write and schedule answer are no longer a pinned bottom panel — per the
 * Figma 정본 they are typed in the transcript's input bar (write-first, #117), so this file is just
 * the input strip now.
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
        // 자유 입력이 무의미한 단계에서는 필드를 닫는다 (#148) — 무엇을 적어도 아무 일이 일어나지
        // 않는 상태에서 커서만 깜빡이면 "고장난 화면"으로 읽힌다. 이유는 placeholder가 말해 준다.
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

/** Mode/phase-aware input placeholder (Figma 정본 per-flow copy). */
private fun placeholderFor(state: ChatContract.State): String = when {
    // 입력바가 닫힌 두 상황 (#148) — 왜 못 쓰는지를 placeholder가 대신 말한다.
    state.entry == ChatEntry.AllDone -> "오늘은 여기까지예요"
    state.mode == ChatMode.Split && state.splitTarget == null && state.pickTargets.isNotEmpty() ->
        "위에서 쪼갤 일을 골라주세요"

    // BD 저장 후 쪼개기 질문 단계 (#131): 진행은 선택 카드로 — 온보딩에선 자유 입력이 no-op이므로
    // placeholder가 그 이유를 안내한다 (일반 챗도 동일 카피, 새 BD 입력 자체는 허용).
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
