package com.untangle.feature.chat.data.repository

import com.google.common.truth.Truth.assertThat
import com.untangle.feature.chat.domain.model.StoredMessage
import com.untangle.feature.chat.domain.model.StoredRow
import com.untangle.feature.chat.presentation.contract.state.MessageUiState
import com.untangle.feature.chat.presentation.contract.state.SubtaskUiState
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

    @Test
    fun `split card saved before baselineSubtasks existed restores with null baseline subtasks`() {
        val payload = """{"type":"split_card","id":"split#p#1","parent":{"id":"p","title":"t"},""" +
            """"subtasks":[{"id":"s","title":"x"}],"sessionId":"s","baseline":{"id":"p","title":"t"},"turnIndex":1}"""

        val card = StoredRow(0, StoredMessage("split#p#1", payload)).toUiState() as MessageUiState.SplitCard

        assertThat(card.baseline).isEqualTo(TaskUiState("p", "t"))
        assertThat(card.baselineSubtasks).isNull()
    }

    @Test
    fun `split card baseline subtasks keep an empty list distinct from null across the stored round trip`() {
        fun restore(baselineSubtasks: List<SubtaskUiState>?): MessageUiState.SplitCard {
            val card = MessageUiState.SplitCard(
                id = "split#p#1",
                parent = TaskUiState("p", "t"),
                subtasks = emptyList(),
                baseline = TaskUiState("p", "t"),
                baselineSubtasks = baselineSubtasks,
            )
            return StoredRow(0, card.toStored()).toUiState() as MessageUiState.SplitCard
        }

        assertThat(restore(emptyList()).baselineSubtasks).isEmpty()
        assertThat(restore(null).baselineSubtasks).isNull()
    }

    @Test
    fun `ai row saved with the old question format restores as an ai message without a bundle`() {
        val payload = """{"type":"ai","id":"ai#1","text":"intro","sessionId":"s","turnIndex":1,""" +
            """"questions":[{"text":"q","options":["a","b"]}]}"""

        val ai = StoredRow(0, StoredMessage("ai#1", payload)).toUiState() as MessageUiState.Ai

        assertThat(ai.text).isEqualTo("intro")
        assertThat(ai.questions).isEmpty()
        assertThat(ai.questionSetId).isNull()
    }
}
