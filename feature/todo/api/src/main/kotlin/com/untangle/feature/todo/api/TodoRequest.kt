package com.untangle.feature.todo.api

import com.untangle.core.deeplink.Source
import com.untangle.core.navigation.request.NavRequest
import kotlinx.serialization.Serializable

@Serializable
sealed interface TodoRequest : NavRequest {
    /** null이면 진입 이벤트를 기록하지 않는다. */
    val source: Source.Widget?

    @Serializable
    data class ShowInbox(
        override val id: String,
        override val source: Source.Widget? = null,
    ) : TodoRequest

    @Serializable
    data class Add(
        override val id: String,
        override val source: Source.Widget? = null,
    ) : TodoRequest
}
