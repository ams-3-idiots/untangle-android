package com.untangle.core.navigation.request

import androidx.navigation3.runtime.NavKey
import com.untangle.core.deeplink.Source
import com.untangle.core.navigation.Navigator
import kotlinx.serialization.Serializable
import java.util.UUID

/** 받는 쪽은 [id]로 같은 요청의 중복 처리를 거른다 — 진입마다 [newRequestId]로 새로 만든다. */
interface TopLevelRequest {
    val id: String
}

/** 요청을 싣는 키. [Navigator]는 [request]가 있는지만 보고 내용은 읽지 않는다. */
interface RequestKey : NavKey {
    val request: TopLevelRequest?
}

@Serializable
sealed interface PlanRequest : TopLevelRequest {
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

    /** [date]는 `YYYY-MM-DD`다. 생성자에 [Source]를 두지 않아 `core:deeplink`를 모르는 모듈도 만든다. */
    @Serializable
    data class ShowDay(
        val date: String,
        override val id: String,
    ) : PlanRequest {
        override val source: Source? get() = null
    }
}

fun newRequestId(): String = UUID.randomUUID().toString()
