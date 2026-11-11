package com.untangle.core.calendar.model

/** 끝은 포함하지 않는다. */
data class TimeRange(val startMillis: Long, val endMillisExclusive: Long) {
    init {
        require(startMillis < endMillisExclusive) { "기간의 시작이 끝보다 앞서야 합니다" }
    }
}
