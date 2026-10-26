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
import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.untangle.feature.chat.R
import com.untangle.core.ui.component.resolve
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import com.untangle.feature.chat.presentation.util.displayText
import com.untangle.core.common.ui.UiText
import java.util.Locale

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class TranscriptPayloadTest {

    @Test
    fun `legacy dump intro resolves display resource without rewriting stored payload`() {
        val payload = """{"type":"ai","id":"dump_intro","text":"지금 생각나는 일들을 전부 말씀해주세요!\n제가 정리해드릴게요"}"""
        val restored = StoredRow(0, StoredMessage("dump_intro", payload)).toUiState() as MessageUiState.Ai
        assertThat(restored.displayText()).isInstanceOf(UiText.Res::class.java)
        val context = ApplicationProvider.getApplicationContext<Context>()
        assertThat(restored.displayText().resolve(context)).isEqualTo(context.getString(R.string.chat_preset_dump_intro_1))
        assertThat(restored.toStored().payload).contains("지금 생각나는 일들을")
        assertThat(restored.copy(id = "turn#1", sessionId = "server").displayText()).isEqualTo(UiText.Raw(restored.text))
    }

    @Test
    fun `old user sentence stays verbatim and new generated sentence keeps wire text and display arguments`() {
        val payload = """{"type":"user","text":"내 할 일 쪼개줘"}"""
        val old = StoredRow(0, StoredMessage("", payload)).toUiState() as MessageUiState.User
        assertThat(old.displayText(Locale.KOREAN, joinsWithComma = true)).isEqualTo(UiText.Raw("내 할 일 쪼개줘"))
        val generated = MessageUiState.User("내 할 일 쪼개줘", preset = "split_request", arguments = listOf("내 할 일"))
        val restored = StoredRow(0, generated.toStored()).toUiState() as MessageUiState.User
        assertThat(restored.text).isEqualTo("내 할 일 쪼개줘")
        assertThat(restored.displayText(Locale.KOREAN, joinsWithComma = true)).isInstanceOf(UiText.Res::class.java)
        val context = ApplicationProvider.getApplicationContext<Context>()
        assertThat(restored.displayText(Locale.KOREAN, joinsWithComma = true).resolve(context)).isEqualTo(context.getString(R.string.chat_preset_split_request, "내 할 일"))
        assertThat((restored.displayText(Locale.KOREAN, joinsWithComma = true) as UiText.Res).args).containsExactly("내 할 일")
        assertThat(old.copy(preset = "future_preset").displayText(Locale.KOREAN, joinsWithComma = true)).isEqualTo(UiText.Raw(old.text))
    }

    @Test
    fun `saved titles join with the display language list separator and old joined rows stay one item`() {
        val saved = MessageUiState.User("청소, 빨래 저장했어", preset = "saved", arguments = listOf("청소", "빨래"))
        val restored = StoredRow(0, saved.toStored()).toUiState() as MessageUiState.User
        assertThat((restored.displayText(Locale.JAPANESE, joinsWithComma = false) as UiText.Res).args).containsExactly("청소、빨래")
        assertThat((restored.displayText(Locale.KOREAN, joinsWithComma = true) as UiText.Res).args).containsExactly("청소, 빨래")
        val old = saved.copy(arguments = listOf("청소, 빨래"))
        assertThat((old.displayText(Locale.JAPANESE, joinsWithComma = false) as UiText.Res).args).containsExactly("청소, 빨래")
    }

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
