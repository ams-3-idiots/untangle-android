package com.untangle.core.calendar.model

/** [ProviderInstance]의 ([ProviderInstance.eventId], [ProviderInstance.originalStartMillis], [ProviderInstance.originalEventId])다. */
data class EventKey(
    val eventId: Long,
    val originalStartMillis: Long,
    val originalEventId: Long?,
)

/** [key] 회차에서 null인 항목은 그대로 둔다. 참석자·알림·반복 규칙은 고치지 않는다. */
data class ChangedEvent(
    val key: EventKey,
    val startMillis: Long? = null,
    val endMillis: Long? = null,
    val title: String? = null,
    val location: String? = null,
    val description: String? = null,
)

enum class DeleteScope { OCCURRENCE, SERIES }
