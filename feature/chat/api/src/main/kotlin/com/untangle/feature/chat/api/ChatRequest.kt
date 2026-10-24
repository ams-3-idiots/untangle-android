package com.untangle.feature.chat.api

import com.untangle.core.navigation.request.NavRequest
import kotlinx.serialization.Serializable

@Serializable
sealed interface ChatRequest : NavRequest {
    /** 계측 값일 뿐 채팅 동작을 정하지 않는다. */
    val source: String

    @Serializable
    data class Open(
        override val id: String,
        override val source: String,
    ) : ChatRequest

    @Serializable
    data class SplitTask(
        val taskId: String,
        override val id: String,
        override val source: String,
    ) : ChatRequest

    /** 대상 없이 설명용 할 일의 쪼개기 인사로 들어간다. */
    @Serializable
    data class SplitIntro(
        override val id: String,
        override val source: String,
    ) : ChatRequest

    /** [taskIds]는 입력바 칩으로 둘 할 일 id다(목록 순서, 샘플 제외, 10개까지 — 넘기는 쪽이 지킨다). */
    @Serializable
    data class AttachTasks(
        val taskIds: List<String>,
        override val id: String,
        override val source: String,
    ) : ChatRequest
}
