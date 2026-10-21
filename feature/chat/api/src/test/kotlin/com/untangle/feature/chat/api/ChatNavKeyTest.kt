package com.untangle.feature.chat.api

import com.google.common.truth.Truth.assertThat
import kotlinx.serialization.json.Json
import org.junit.Test

class ChatNavKeyTest {

    @Test
    fun chatEntrySource_survivesSerialization() {
        val route = ChatNavKey(itemId = "task", source = "detail_split_more")

        val restored = Json.decodeFromString<ChatNavKey>(Json.encodeToString(route))

        assertThat(restored).isEqualTo(route)
    }

    @Test
    fun olderSavedChatNavKey_canStillBeRestored() {
        val restored = Json.decodeFromString<ChatNavKey>("""{"itemId":"task"}""")

        assertThat(restored.itemId).isEqualTo("task")
        assertThat(restored.source).isEqualTo("unknown")
        assertThat(restored.splitIntro).isFalse()
    }

    @Test
    fun splitIntro_survivesSerialization() {
        val route = ChatNavKey(splitIntro = true)

        val restored = Json.decodeFromString<ChatNavKey>(Json.encodeToString(route))

        assertThat(restored).isEqualTo(route)
        assertThat(restored.splitIntro).isTrue()
    }
}
