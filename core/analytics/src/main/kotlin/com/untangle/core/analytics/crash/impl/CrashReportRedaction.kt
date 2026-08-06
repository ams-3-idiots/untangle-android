package com.untangle.core.analytics.crash.impl

private const val MAX_CAUSE_DEPTH = 8

/**
 * 원격 리포트로 내보낼 사본 — 타입 이름과 스택만 남기고 메시지는 cause 체인까지 전량 버린다.
 * 메시지는 실패 지점의 데이터를 그대로 담는다(역직렬화 예외 메시지의 JSON 조각 = 원격 응답 본문).
 * "안전한 타입의 메시지만 통과"시키는 규칙은 라이브러리의 메시지 포맷 변경 한 번에 조용히 뚫려
 * 두지 않는다 — 기본은 전량 폐기다.
 */
internal fun Throwable.redactedForReport(): Throwable = redact(depth = 0, seen = mutableListOf())

private fun Throwable.redact(depth: Int, seen: MutableList<Throwable>): RedactedThrowable {
    seen += this
    val next = cause
        ?.takeIf { link -> depth < MAX_CAUSE_DEPTH && seen.none { it === link } }
        ?.redact(depth + 1, seen)
    return RedactedThrowable(javaClass.name, next).also { it.stackTrace = stackTrace }
}

/** 그룹핑은 스택 프레임 기준이므로 원본 스택을 그대로 옮겨 붙인다. */
internal class RedactedThrowable(
    typeName: String,
    cause: Throwable?,
) : Throwable(typeName, cause)
