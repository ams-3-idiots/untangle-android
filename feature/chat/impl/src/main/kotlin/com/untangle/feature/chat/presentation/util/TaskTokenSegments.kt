package com.untangle.feature.chat.presentation.util

// 토큰 형식은 domain의 `taskTokenMessage`가 만든 것과 같아야 한다 — 서로 맞물림은 TaskTokenSegmentsTest가 잠근다.
private val TASK_TOKEN = Regex("""\{\{task:([A-Za-z0-9-]+)\}\}""")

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
