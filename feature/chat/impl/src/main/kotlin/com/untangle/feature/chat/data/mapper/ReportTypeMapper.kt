package com.untangle.feature.chat.data.mapper

import com.untangle.feature.chat.domain.model.ReportType

/** 명시적 `when` — enum 리네임이 wire 값을 조용히 바꾸지 않게. */
internal fun ReportType.toWire(): String = when (this) {
    ReportType.INACCURATE -> "INACCURATE"
    ReportType.INCOMPLETE_RESPONSE -> "INCOMPLETE_RESPONSE"
    ReportType.CONTENT_REPORT -> "CONTENT_REPORT"
    ReportType.OTHER -> "OTHER"
}
