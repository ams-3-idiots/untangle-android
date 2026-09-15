package com.untangle.feature.onboarding.presentation.contract.constants

import com.untangle.core.common.ui.uiText
import com.untangle.feature.onboarding.R
import com.untangle.feature.onboarding.presentation.contract.state.MessageUiState

internal val Greeting = MessageUiState.Ai("onb_greeting", uiText(R.string.onboarding_bubble_greeting))
internal val Ask = MessageUiState.Ai("onb_ask", uiText(R.string.onboarding_bubble_ask))
internal val Done = MessageUiState.Ai("onb_done", uiText(R.string.onboarding_bubble_done))
internal val GreetingHistory: List<MessageUiState> = listOf(Greeting, Ask)

/** 고르면 [splitRequestText] 턴으로 서버에 간다 — 화면 라벨이 곧 페이로드라 리소스가 아니다. */
internal val ONBOARDING_PICKS: List<String> = listOf("방 청소하기", "밀린 메일 답장하기", "여행 계획 세우기")

internal fun splitRequestText(title: String): String = "$title 쪼개줘"
