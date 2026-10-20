package com.untangle.feature.notice.domain.model

internal class NoticeFailure(
    val reason: NoticeFailureReason,
    cause: Throwable? = null,
) : Throwable(reason.name, cause)

internal enum class NoticeFailureReason {
    INVALID_RESPONSE,
    REMOTE,
    OFFLINE,
    UNKNOWN,
}
