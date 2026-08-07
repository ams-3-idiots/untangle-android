package com.untangle.core.network.error

/** 피처별 처리 대신 공통 정책으로 보내야 하는 실패 — 인증(401)·리소스 부재(404)·서버 실패(5xx). */
fun HttpResponseException.isCommonErrorHandling(): Boolean =
    rawCode == 401 || rawCode == 404 || rawCode >= 500
