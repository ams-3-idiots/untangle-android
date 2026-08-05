package com.untangle.core.network.error

/**
 * 비2xx의 단일 실패 타입 — 원본 에러 본문은 `cause?.message`로 운반한다([matchErrorTypeOrNull]이
 * 매칭하는 값). 전송 실패(연결 없음·소켓·타임아웃)는 이 타입이 **아니다** — 호출 자체에서
 * [java.io.IOException]으로 나온다.
 */
class HttpResponseException(
    val status: HttpResponseStatus,
    val rawCode: Int,
    val errorRequestUrl: String,
    msg: String? = null,
    cause: Throwable? = null,
) : Exception(msg, cause)
