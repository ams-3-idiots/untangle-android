package com.untangle.feature.chat.presentation.util

import com.google.common.truth.Truth.assertThat
import com.untangle.feature.chat.domain.model.taskTokenMessage
import org.junit.Test

class TaskTokenSegmentsTest {

    @Test
    fun `토큰과 글을 문자열 순서대로 가른다`() {
        assertThat(taskTokenSegments("{{task:a-1}} {{task:B2}} 뭐부터 할까")).containsExactly(
            MessageSegment.TaskRef("a-1"),
            MessageSegment.TaskRef("B2"),
            MessageSegment.Text("뭐부터 할까"),
        ).inOrder()
    }

    @Test
    fun `형식이 맞지 않는 토큰 글자는 글 그대로 남는다`() {
        val text = "{{task:}} {{task:a b}} {task:a} {{task:a}"

        assertThat(taskTokenSegments(text)).containsExactly(MessageSegment.Text(text))
    }

    @Test
    fun `토큰이 없는 옛 메시지는 글 조각 하나다`() {
        assertThat(taskTokenSegments("오늘 뭐 하지")).containsExactly(MessageSegment.Text("오늘 뭐 하지"))
    }

    @Test
    fun `만든 문장을 다시 가르면 같은 순서의 토큰과 글이 나온다`() {
        assertThat(taskTokenSegments(taskTokenMessage(listOf("a", "b"), "글"))).containsExactly(
            MessageSegment.TaskRef("a"),
            MessageSegment.TaskRef("b"),
            MessageSegment.Text("글"),
        ).inOrder()
    }
}
