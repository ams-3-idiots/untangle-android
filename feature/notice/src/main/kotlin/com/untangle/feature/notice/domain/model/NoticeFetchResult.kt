package com.untangle.feature.notice.domain.model

internal sealed interface NoticeFetchResult {
    data class Success(val notices: List<Notice>) : NoticeFetchResult

    data class Failure(val reason: NoticeFetchFailureReason) : NoticeFetchResult
}

internal enum class NoticeFetchFailureReason {
    INVALID_RESPONSE,
    REMOTE,
    OFFLINE,
    UNKNOWN,
}
