package com.untangle.feature.chat.api

import com.google.common.truth.Truth.assertThat
import kotlinx.serialization.json.Json
import org.junit.Test

class ChatRouteTest {

    @Test
    fun chatEntrySource_survivesSerialization() {
        val route = ChatRoute(itemId = "task", source = "detail_split_more")

        val restored = Json.decodeFromString<ChatRoute>(Json.encodeToString(route))

        assertThat(restored).isEqualTo(route)
    }

    @Test
    fun olderSavedChatRoute_canStillBeRestored() {
        val restored = Json.decodeFromString<ChatRoute>("""{"itemId":"task"}""")

        assertThat(restored.itemId).isEqualTo("task")
        assertThat(restored.source).isEqualTo("unknown")
        assertThat(restored.splitIntro).isFalse()
    }

    @Test
    fun splitIntro_survivesSerialization() {
        val route = ChatRoute(splitIntro = true)

        val restored = Json.decodeFromString<ChatRoute>(Json.encodeToString(route))

        assertThat(restored).isEqualTo(route)
        assertThat(restored.splitIntro).isTrue()
    }
}
