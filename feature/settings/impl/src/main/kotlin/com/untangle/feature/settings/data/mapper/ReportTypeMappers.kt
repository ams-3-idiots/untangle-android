package com.untangle.feature.settings.data.mapper

import com.untangle.feature.settings.domain.model.ReportType

// wire 코드는 feature:chat `toWire()`와 같은 서버 계약 — 정렬 유지.
internal fun ReportType.toWire(): String = when (this) {
    ReportType.INACCURATE -> "INACCURATE"
    ReportType.INCOMPLETE_RESPONSE -> "INCOMPLETE_RESPONSE"
    ReportType.CONTENT_REPORT -> "CONTENT_REPORT"
    ReportType.OTHER -> "OTHER"
}
