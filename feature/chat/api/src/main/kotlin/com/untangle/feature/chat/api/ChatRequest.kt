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

    /** [taskIds]는 입력바 칩으로 둘 할 일 id다(목록 순서, 샘플 제외, 10개까지 — 넘기는 쪽이 지킨다). */
    @Serializable
    data class AttachTasks(
        val taskIds: List<String>,
        override val id: String,
        override val source: String,
    ) : ChatRequest

    /** 열자마자 듣기를 시작한다. [widgetKind]는 위젯이 보낸 진입일 때만 있다(`WidgetKind.wire`). */
    @Serializable
    data class StartMic(
        override val id: String,
        override val source: String,
        val widgetKind: String?,
    ) : ChatRequest
}
