package com.untangle.feature.chat.api

import com.google.common.truth.Truth.assertThat
import kotlinx.serialization.json.Json
import org.junit.Test

class ChatNavKeyTest {

    @Test
    fun requests_surviveSerialization() {
        listOf(
            ChatRequest.Open(id = "r", source = "empty_state"),
            ChatRequest.SplitTask(taskId = "task", id = "r", source = "detail_split_more"),
            ChatRequest.SplitIntro(id = "r", source = "detail_split"),
            ChatRequest.AttachTasks(taskIds = listOf("b", "a"), id = "r", source = "todo_select"),
        ).forEach { request ->
            val key = ChatNavKey(request)

            assertThat(Json.decodeFromString<ChatNavKey>(Json.encodeToString(key))).isEqualTo(key)
        }
    }
}
