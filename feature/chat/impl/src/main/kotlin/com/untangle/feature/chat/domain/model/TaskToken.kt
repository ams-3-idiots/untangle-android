package com.untangle.feature.chat.domain.model

/**
 * 사용자 메시지 안에서 할 일 하나를 가리키는 `{{task:<할 일 id>}}` 토큰. 서버로 보내는 문장과 Room에 남는
 * 사용자 행이 같은 문자열이라 이 형식이 저장 계약이다 — 읽는 쪽(`presentation/util/TaskTokenSegments.kt`)은 이 형식에 맞춘다.
 *
 * 칩 순서대로 토큰을 공백 하나로 잇고, 글이 있으면 공백 하나 뒤에 붙인다.
 */
internal fun taskTokenMessage(taskIds: List<String>, text: String): String =
    (taskIds.map { "{{task:$it}}" } + text).filter { it.isNotEmpty() }.joinToString(" ")
