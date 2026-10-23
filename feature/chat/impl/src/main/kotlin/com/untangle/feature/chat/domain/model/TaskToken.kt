package com.untangle.feature.chat.domain.model

/**
 * 사용자 메시지 안에서 할 일 하나를 가리키는 `{{task:<할 일 id>}}` 토큰. 서버로 보내는 문장과 Room에 남는
 * 사용자 행이 같은 문자열이라 이 형식이 저장 계약이다 — 만드는 쪽과 읽는 쪽 모두 이 파일만 쓴다.
 */
private val TASK_TOKEN = Regex("""\{\{task:([A-Za-z0-9-]+)\}\}""")

/** 칩 순서대로 토큰을 공백 하나로 잇고, 글이 있으면 공백 하나 뒤에 붙인다. */
internal fun taskTokenMessage(taskIds: List<String>, text: String): String =
    (taskIds.map { "{{task:$it}}" } + text).filter { it.isNotEmpty() }.joinToString(" ")

internal sealed interface MessageSegment {
    data class Text(val text: String) : MessageSegment
    data class TaskRef(val taskId: String) : MessageSegment
}

/** 형식에 꼭 맞는 토큰만 [MessageSegment.TaskRef]로 가르고, 나머지 글자는 순서대로 [MessageSegment.Text]로 둔다. */
internal fun taskTokenSegments(message: String): List<MessageSegment> = buildList {
    var cursor = 0
    TASK_TOKEN.findAll(message).forEach { match ->
        message.substring(cursor, match.range.first).trim().takeIf { it.isNotEmpty() }?.let { add(MessageSegment.Text(it)) }
        add(MessageSegment.TaskRef(match.groupValues[1]))
        cursor = match.range.last + 1
    }
    message.substring(cursor).trim().takeIf { it.isNotEmpty() }?.let { add(MessageSegment.Text(it)) }
}
