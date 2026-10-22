package com.untangle.feature.chat.api

import com.untangle.core.navigation.request.NavRequest
import kotlinx.serialization.Serializable

/**
 * [itemId]는 쪼갤 대상 할 일, [splitIntro]는 대상 없이 설명용 할 일의 쪼개기 인사로 들어가는지다(둘을 함께 쓰지 않는다).
 * [taskIds]는 입력바 칩으로 둘 할 일 id다(목록 순서, 샘플 제외, 10개까지 — 넘기는 쪽이 지킨다).
 * [source]는 계측 값일 뿐 채팅 동작을 정하지 않는다.
 */
@Serializable
data class ChatRequest(
    override val id: String,
    val source: String,
    val itemId: String? = null,
    val splitIntro: Boolean = false,
    // 요청은 탭 스택과 함께 JSON으로 저장된다 — 기본값이 있어야 이 필드 없이 저장된 상태가 복원된다.
    val taskIds: List<String> = emptyList(),
) : NavRequest
