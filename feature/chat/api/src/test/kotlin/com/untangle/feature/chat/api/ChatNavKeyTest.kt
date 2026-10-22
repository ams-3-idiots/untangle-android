package com.untangle.feature.chat.api

import com.google.common.truth.Truth.assertThat
import kotlinx.serialization.json.Json
import org.junit.Test

class ChatNavKeyTest {

    @Test
    fun request_survivesSerialization() {
        val key = ChatNavKey(ChatRequest(id = "r", source = "detail_split_more", itemId = "task", splitIntro = true))

        val restored = Json.decodeFromString<ChatNavKey>(Json.encodeToString(key))

        assertThat(restored).isEqualTo(key)
    }

    @Test
    fun taskIds_keepOrderThroughSerialization() {
        val key = ChatNavKey(ChatRequest(id = "r", source = "todo_select", taskIds = listOf("b", "a")))

        assertThat(Json.decodeFromString<ChatNavKey>(Json.encodeToString(key))).isEqualTo(key)
    }

    @Test
    fun requestSavedWithoutTaskIds_restoresEmptyList() {
        val restored = Json.decodeFromString<ChatNavKey>("""{"request":{"id":"r","source":"fab"}}""")

        assertThat(restored.request?.taskIds).isEmpty()
    }
}
