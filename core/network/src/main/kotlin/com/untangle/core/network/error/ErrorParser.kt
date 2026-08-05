package com.untangle.core.network.error

/** 원본 에러 본문(`cause?.message` — [com.untangle.core.network.checkResponse]가 실어 보낸다)을 피처 소유 [HttpErrorType]과 매칭한다. */
inline fun <reified E> HttpResponseException.matchErrorTypeOrNull(): E?
    where E : Enum<E>, E : HttpErrorType =
    enumValues<E>().firstOrNull { it.type == cause?.message && it.isHandledOnDomain }

/** 피처별 처리 대신 공통 정책으로 보내야 하는 실패 — 인증(401)·리소스 부재(404)·서버 실패(5xx). */
fun HttpResponseException.isCommonErrorHandling(): Boolean =
    rawCode == 401 || rawCode == 404 || rawCode >= 500
