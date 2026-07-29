package com.untangle.feature.login.data.repository

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.util.Base64

/**
 * 계측 user id를 얻는 **유일한 지점**. 서버 `TokenResponse`는 userId를 주지 않으므로(응답 3필드:
 * accessToken/refreshToken/expiresInSeconds) access token의 `sub` claim에서 읽는다 — 서버가
 * 필드를 주기 시작하면 그쪽이 정본이고, 교체는 이 함수 하나만 바꾸면 된다.
 *
 * UUID 형태가 아니거나 파싱이 실패하면 **null**이고 호출부는 `setUserId`를 건너뛴다: 틀린 id는
 * 서로 다른 사람의 이벤트를 한 사람으로 합쳐버려 없는 것보다 나쁘다. 어떤 입력에도 throw하지
 * 않는다 — 계측이 로그인을 실패시켜선 안 된다.
 *
 * 서명은 검증하지 않는다(자기 토큰이고 서버가 이미 검증했다). 페이로드는 **base64url**이라
 * 표준 base64 디코더로는 `-`/`_`에서 깨진다.
 */
internal fun analyticsUserId(accessToken: String?): String? {
    val segments = accessToken?.split('.') ?: return null
    if (segments.size != JWT_SEGMENT_COUNT) return null
    val subject = runCatching {
        val payload = Base64.getUrlDecoder().decode(segments[PAYLOAD_INDEX]).decodeToString()
        Json.parseToJsonElement(payload).jsonObject[SUBJECT_CLAIM]?.jsonPrimitive?.contentOrNull
    }.getOrNull()
    return subject?.takeIf(UUID_PATTERN::matches)
}

private const val JWT_SEGMENT_COUNT = 3
private const val PAYLOAD_INDEX = 1
private const val SUBJECT_CLAIM = "sub"

private val UUID_PATTERN =
    Regex("[0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{12}")
