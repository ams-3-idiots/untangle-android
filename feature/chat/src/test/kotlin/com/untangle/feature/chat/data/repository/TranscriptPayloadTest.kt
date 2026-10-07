package com.untangle.feature.chat.data.repository

import com.google.common.truth.Truth.assertThat
import com.untangle.feature.chat.domain.model.StoredMessage
import com.untangle.feature.chat.domain.model.StoredRow
import com.untangle.feature.chat.presentation.contract.state.MessageUiState
import com.untangle.feature.chat.presentation.contract.state.TaskUiState
import com.untangle.feature.chat.presentation.contract.state.toStored
import com.untangle.feature.chat.presentation.contract.state.toTask
import com.untangle.feature.chat.presentation.contract.state.toUiState
import org.junit.Test

class TranscriptPayloadTest {

    @Test
    fun `dump card saved before the planned fields existed restores with both null`() {
        val payload = """{"type":"dump_card","id":"dump#1","items":[""" +
            """{"id":"a","title":"old","estimatedMinutes":30}],"checked":["a"],"sessionId":"s","turnIndex":1}"""

        val card = StoredRow(0, StoredMessage("dump#1", payload)).toUiState() as MessageUiState.DumpCard

        val item = card.items.single()
        assertThat(item.title).isEqualTo("old")
        assertThat(item.estimatedMinutes).isEqualTo(30)
        assertThat(item.plannedFor).isNull()
        assertThat(item.plannedTime).isNull()
    }

    @Test
    fun `planned fields survive the stored round trip and the task conversion`() {
        val item = TaskUiState("a", "t", estimatedMinutes = 60, plannedFor = "2026-10-09", plannedTime = "09:05")
        val card = MessageUiState.DumpCard(id = "dump#1", items = listOf(item), checked = setOf("a"))

        val restored = StoredRow(0, card.toStored()).toUiState() as MessageUiState.DumpCard

        assertThat(restored.items.single()).isEqualTo(item)
        val task = restored.items.single().toTask()
        assertThat(task.plannedFor).isEqualTo("2026-10-09")
        assertThat(task.plannedTime).isEqualTo("09:05")
    }
}
