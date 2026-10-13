package com.untangle.core.navigation.request

import com.untangle.core.deeplink.Source
import kotlinx.serialization.Serializable
import java.util.UUID

/** 받는 쪽은 [id]로 같은 요청의 중복 처리를 거른다 — 진입마다 [newRequestId]로 새로 만든다. */
@Serializable
sealed interface TabRequest {
    val id: String
}

@Serializable
sealed interface PlanRequest : TabRequest {
    /** null이면 진입 이벤트를 기록하지 않는다. */
    val source: Source?

    @Serializable
    data class ShowToday(
        override val id: String,
        override val source: Source? = null,
    ) : PlanRequest

    @Serializable
    data class AddToday(
        override val id: String,
        override val source: Source? = null,
    ) : PlanRequest

    @Serializable
    data class OpenTask(
        val taskId: String,
        override val id: String,
        val isSample: Boolean = false,
        override val source: Source? = null,
    ) : PlanRequest
}

fun newRequestId(): String = UUID.randomUUID().toString()
