package com.untangle.feature.chat

import com.untangle.core.database.model.TaskEntity
import com.untangle.core.network.error.HttpResponseException
import com.untangle.core.network.error.HttpResponseStatus
import com.untangle.feature.chat.domain.model.ConversationKind
import com.untangle.feature.chat.domain.model.ConversationWindow
import com.untangle.feature.chat.domain.model.HomeSnapshot
import com.untangle.feature.chat.domain.model.SavedTodo
import com.untangle.feature.chat.domain.model.StoredMessage
import com.untangle.feature.chat.domain.model.StoredRow
import com.untangle.feature.chat.presentation.contract.state.MessageUiState
import com.untangle.feature.chat.presentation.contract.state.toUiState
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.map

internal fun savedTodo(
    id: String,
    title: String = "saved-$id",
    estimatedMinutes: Int? = null,
): SavedTodo = SavedTodo(id = id, title = title, estimatedMinutes = estimatedMinutes)

internal fun homeSnapshot(
    active: List<SavedTodo> = emptyList(),
    doneCount: Int = 0,
): HomeSnapshot = HomeSnapshot(activeTasks = active, doneCount = doneCount)

internal fun taskEntity(
    id: String,
    title: String = "task-$id",
    memo: String? = null,
    importance: Int? = null,
    estimatedMinutes: Int? = null,
    plannedFor: String? = null,
    status: String = "active",
    parentId: String? = null,
    sortOrder: Long = 1024L,
    remindAt: String? = null,
    createdAt: String = "2026-07-13T00:00:00.000Z",
    updatedAt: String = "2026-07-13T00:00:00.000Z",
): TaskEntity = TaskEntity(
    id = id,
    title = title,
    memo = memo,
    importance = importance,
    estimatedMinutes = estimatedMinutes,
    plannedFor = plannedFor,
    status = status,
    parentId = parentId,
    sortOrder = sortOrder,
    remindAt = remindAt,
    createdAt = createdAt,
    updatedAt = updatedAt,
)

/** [body]는 `checkResponse`가 싣는 그대로의 에러 본문 원문(`cause.message`). */
internal fun httpError(
    status: HttpResponseStatus,
    rawCode: Int = status.code,
    body: String? = null,
): HttpResponseException = HttpResponseException(
    status = status,
    rawCode = rawCode,
    errorRequestUrl = "https://api.example/api/v1/x",
    msg = "boom",
    cause = body?.let(::Throwable),
)

/**
 * `ChatRepository` 대화 저장 계약의 메모리 판 — append는 뒤에 붙고, replace는 같은 자리(seq)에서 바뀌며,
 * start는 그 종류의 포인터만 옮기고 옛 대화를 남긴다. 쓰기마다 구독이 새 창을 받는다.
 */
internal class FakeConversationStore {

    private class Conversation(val kind: ConversationKind) {
        val rows = mutableListOf<StoredRow>()
        var nextSeq = 0
        var serverSessionId: String? = null
        var turnSeq = 0
    }

    private val byId = linkedMapOf<String, Conversation>()
    private val pointers = mutableMapOf<ConversationKind, String>()
    private val writes = MutableStateFlow(0)

    fun observe(kind: ConversationKind, limit: Int): Flow<ConversationWindow?> = writes.map {
        val id = pointers[kind] ?: return@map null
        val conversation = byId.getValue(id)
        ConversationWindow(
            conversationId = id,
            serverSessionId = conversation.serverSessionId,
            turnSeq = conversation.turnSeq,
            messages = conversation.rows.takeLast(limit),
            hasMore = conversation.rows.size > limit,
        )
    }

    fun start(kind: ConversationKind, seed: List<StoredMessage>): String {
        val id = "$kind-${byId.size + 1}"
        byId[id] = Conversation(kind).apply { seed.forEach { add(it) } }
        pointers[kind] = id
        writes.value++
        return id
    }

    fun append(conversationId: String, message: StoredMessage) = write(conversationId) { add(message) }

    fun update(conversationId: String, messageId: String, payload: String) = write(conversationId) {
        rows.replaceAll { if (it.messageId == messageId) it.copy(payload = payload) else it }
    }

    fun replace(conversationId: String, oldMessageId: String, message: StoredMessage) = write(conversationId) {
        rows.replaceAll {
            if (it.messageId == oldMessageId) StoredRow(it.seq, message.messageId, message.payload) else it
        }
    }

    fun setServerSession(conversationId: String, serverSessionId: String?) =
        writePointed(conversationId) { this.serverSessionId = serverSessionId }

    fun setTurnSeq(conversationId: String, turnSeq: Int) =
        writePointed(conversationId) { this.turnSeq = turnSeq }

    fun pointer(kind: ConversationKind): String? = pointers[kind]

    fun conversationIds(kind: ConversationKind): List<String> =
        byId.filterValues { it.kind == kind }.keys.toList()

    fun messages(conversationId: String): List<MessageUiState> =
        byId.getValue(conversationId).rows.mapNotNull { it.toUiState() }

    private fun Conversation.add(message: StoredMessage) {
        rows += StoredRow(nextSeq++, message.messageId, message.payload)
    }

    private fun write(conversationId: String, block: Conversation.() -> Unit) {
        byId.getValue(conversationId).block()
        writes.value++
    }

    private fun writePointed(conversationId: String, block: Conversation.() -> Unit) {
        if (pointers[byId.getValue(conversationId).kind] == conversationId) write(conversationId, block)
    }
}
