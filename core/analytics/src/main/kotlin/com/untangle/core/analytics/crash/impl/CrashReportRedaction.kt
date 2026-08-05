package com.untangle.core.analytics.crash.impl

/** cause 체인 보존 상한 — 우리 경로의 실제 체인은 3~4단이라 그 위는 진단이 아니라 래핑 잡음이다. */
private const val MAX_CAUSE_DEPTH = 8

/**
 * 원격 리포트로 내보낼 사본을 만든다 — 타입 이름과 스택 트레이스만 남기고 메시지는 전부 버린다.
 *
 * 타입 이름은 컴파일 시점에 고정된 상수라 실행 중 얻은 내용이 섞일 수 없지만, 메시지는 실패 지점의
 * 데이터를 그대로 담는다(역직렬화 예외 메시지의 JSON 조각 = 원격 응답 본문).
 * "안전한 타입의 메시지만 통과"시키는 규칙을 두지 않는 이유는, 그 규칙이 라이브러리의 메시지 포맷
 * 변경 한 번에 조용히 뚫리기 때문이다 — 기본은 전량 폐기다.
 */
internal fun Throwable.redactedForReport(): Throwable = redact(depth = 0, seen = mutableListOf())

private fun Throwable.redact(depth: Int, seen: MutableList<Throwable>): RedactedThrowable {
    seen += this
    val next = cause
        ?.takeIf { link -> depth < MAX_CAUSE_DEPTH && seen.none { it === link } }
        ?.redact(depth + 1, seen)
    return RedactedThrowable(javaClass.name, next).also { it.stackTrace = stackTrace }
}

/**
 * `message` 가 원래 예외의 FQCN이라 콘솔 제목이 `RedactedThrowable: <원래 타입>` 으로 읽힌다.
 * 그룹핑은 스택 프레임 기준이므로 원본 스택을 그대로 옮겨 붙인다.
 */
internal class RedactedThrowable(
    typeName: String,
    cause: Throwable?,
) : Throwable(typeName, cause)
