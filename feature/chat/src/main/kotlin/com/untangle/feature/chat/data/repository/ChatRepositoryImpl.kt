package com.untangle.feature.chat.data.repository

import com.untangle.core.analytics.crash.api.CrashReporter
import com.untangle.core.analytics.tti.TtiStage
import com.untangle.core.analytics.tti.TtiTracker
import com.untangle.core.common.result.runCatchingCancellable
import com.untangle.core.common.time.logicalTodayKey
import com.untangle.core.common.time.utcNowIsoMillis
import com.untangle.core.database.TransactionRunner
import com.untangle.core.database.dao.TaskDao
import com.untangle.core.database.model.TaskEntity
import com.untangle.core.datastore.user.UserPreferencesDataSource
import com.untangle.core.network.error.HttpResponseException
import com.untangle.core.network.error.HttpResponseStatus
import com.untangle.feature.chat.data.local.ChatConversationDao
import com.untangle.feature.chat.data.local.ChatMessageEntity
import com.untangle.feature.chat.data.local.ChatSessionEntity
import com.untangle.feature.chat.data.mapper.toCode
import com.untangle.feature.chat.data.remote.datasource.ChatRemoteDataSource
import com.untangle.feature.chat.data.remote.dto.ChatTurnRequest
import com.untangle.feature.chat.data.remote.dto.ProblemDto
import com.untangle.feature.chat.data.remote.dto.toChatTurn
import com.untangle.feature.chat.data.remote.dto.toRequestDto
import com.untangle.feature.chat.domain.model.ChatOutcome
import com.untangle.feature.chat.domain.model.ChatRecord
import com.untangle.feature.chat.domain.model.ChatRecordMessage
import com.untangle.feature.chat.domain.model.ChatTurn
import com.untangle.feature.chat.domain.model.HomeSnapshot
import com.untangle.feature.chat.domain.model.SavedTodo
import com.untangle.feature.chat.domain.model.SessionSubtask
import com.untangle.feature.chat.domain.model.SessionTask
import com.untangle.feature.chat.domain.model.TaskStatus
import com.untangle.feature.chat.domain.repository.ChatRepository
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.serialization.json.Json
import java.io.IOException
import java.util.UUID
import javax.inject.Inject

internal class ChatRepositoryImpl @Inject constructor(
    private val dao: TaskDao,
    private val remote: ChatRemoteDataSource,
    private val crashReporter: CrashReporter,
    private val userPreferences: UserPreferencesDataSource,
    private val tti: TtiTracker,
    private val transactions: TransactionRunner,
    private val conversations: ChatConversationDao,
) : ChatRepository {


    override fun observeUserName(): Flow<String?> = userPreferences.userName

    override suspend fun getSplitTargetTitle(id: String): String? = dao.getTask(id)?.title

    // 홈이 보는 **똑같은 두 스트림**의 [first]를 접는다 — 챗이 세는 "오늘 N개"는 홈 카드 개수와
    // 정의상 같은 수여야 하므로 쿼리를 나누면 어긋난다.
    override suspend fun homeSnapshot(): HomeSnapshot {
        val today = logicalTodayKey()
        val subtaskCounts = dao.observeSubtasks().first().groupingBy { it.parentId }.eachCount()
        return HomeSnapshot(
            activeTasks = dao.observeActive(today).first().map {
                SavedTodo(
                    id = it.id,
                    title = it.title,
                    estimatedMinutes = it.estimatedMinutes,
                    subtaskCount = subtaskCounts[it.id] ?: 0,
                )
            },
            doneCount = dao.observeDone(today).first().size,
        )
    }

    // 홈과 같은 스트림·같은 순서로 읽는다 — 요청에 싣는 목록은 오늘의 활성 할 일 전부다.
    override suspend fun sessionTasks(): List<SessionTask> =
        dao.observeActive(logicalTodayKey()).first().map { task ->
            SessionTask(
                id = task.id,
                title = task.title,
                description = task.memo.orEmpty(),
                remindAt = task.remindAt,
                estimatedMinutes = task.estimatedMinutes,
                subtasks = dao.observeSubtasks(task.id).first()
                    .filter { it.status == TaskStatus.ACTIVE.toCode() }
                    .sortedBy { it.sortOrder }
                    .map { SessionSubtask(id = it.id, title = it.title) },
            )
        }

    override suspend fun applyTurn(
        sessionId: String,
        sent: List<SessionTask>,
        received: List<SessionTask>,
    ): List<SessionTask> = transactions.run {
        // 두 시각 모두 턴당 1회 — 항목마다 계산하면 04:00 경계를 걸친 반영에서 형제가 다른 날로 갈린다.
        val now = utcNowIsoMillis()
        val today = logicalTodayKey()
        val sentById = sent.associateBy { it.id }

        /** @return 반영했으면 true, 건너뛰었으면 false(하위도 손대지 않는다). */
        suspend fun applyNode(
            id: String,
            title: String,
            description: String?,
            sentTitle: String?,
            sentDescription: String?,
            parentId: String?,
            sortOrder: Long,
        ): Boolean {
            val existing = dao.getTask(id)
            when {
                // 대기 중 사용자가 지운 항목 — 서버는 아직 모른다. 되살리지 않는다.
                existing == null && sentTitle != null -> return false
                existing == null -> dao.upsert(
                    TaskEntity(
                        id = id,
                        title = title,
                        memo = description?.ifBlank { null },
                        plannedFor = today,
                        status = TaskStatus.ACTIVE.toCode(),
                        parentId = parentId,
                        sortOrder = sortOrder,
                        // 새 항목만 출처를 남긴다 — 기존 행의 source_session_id는 첫 출처가 정본이다.
                        sourceSessionId = sessionId,
                        createdAt = now,
                        updatedAt = now,
                    ),
                )
                // 대기 중 완료·보관된 항목은 상태도 내용도 지킨다.
                existing.status != TaskStatus.ACTIVE.toCode() -> return false
                else -> {
                    // D8: 보낸 뒤 사용자가 고친 값이 서버 스냅샷을 이긴다.
                    val mergedTitle =
                        if (sentTitle != null && existing.title != sentTitle) existing.title else title
                    val mergedMemo = when {
                        description == null -> existing.memo // 하위 단계엔 설명 축이 없다
                        sentDescription != null && existing.memo.orEmpty() != sentDescription -> existing.memo
                        else -> description.ifBlank { null }
                    }
                    dao.updateSnapshot(id, mergedTitle, mergedMemo, sortOrder, now)
                }
            }
            return true
        }

        received.forEachIndexed { index, task ->
            val sentTask = sentById[task.id]
            val applied = applyNode(
                id = task.id,
                title = task.title,
                description = task.description,
                sentTitle = sentTask?.title,
                sentDescription = sentTask?.description,
                parentId = null,
                sortOrder = (index + 1) * SORT_ORDER_GAP,
            )
            if (!applied) return@forEachIndexed

            val sentSubtasks = sentTask?.subtasks.orEmpty().associateBy { it.id }
            task.subtasks.forEachIndexed { subIndex, subtask ->
                applyNode(
                    id = subtask.id,
                    title = subtask.title,
                    description = null,
                    sentTitle = sentSubtasks[subtask.id]?.title,
                    sentDescription = null,
                    parentId = task.id,
                    sortOrder = (subIndex + 1) * SORT_ORDER_GAP,
                )
            }
        }

        sessionTasks()
    }

    override suspend fun setOnboardingChatDone() {
        userPreferences.setOnboardingChatDone()
    }

    override suspend fun loadConversation(): ChatRecord? {
        val pointer = conversations.getSession() ?: return null
        return ChatRecord(
            sessionId = if (pointer.expired) null else pointer.sessionId,
            turnSeq = pointer.turnSeq,
            messages = conversations.getMessages(pointer.sessionId).toRecordMessages(),
        )
    }

    override suspend fun saveConversation(record: ChatRecord) {
        val sid = requireNotNull(record.sessionId) { "saveConversation requires a sessionId" }
        conversations.replace(
            ChatSessionEntity(sessionId = sid, expired = false, turnSeq = record.turnSeq),
            record.toRows(sid),
        )
    }

    override suspend fun startNewConversation() {
        conversations.deleteSession()
    }

    override suspend fun expireSession() {
        conversations.markExpired()
    }

    override suspend fun markDone(ids: List<String>) {
        val now = utcNowIsoMillis()
        ids.forEach { dao.setStatus(id = it, status = TaskStatus.DONE.toCode(), updatedAt = now) }
    }

    override suspend fun setEstimateAndReminder(id: String, estimatedMinutes: Int?, remindAt: String?) {
        val now = utcNowIsoMillis()
        dao.setEstimatedMinutes(id = id, minutes = estimatedMinutes, updatedAt = now)
        dao.setRemindAt(id = id, remindAt = remindAt, updatedAt = now)
    }

    override suspend fun chat(
        sessionId: String,
        message: String,
        tasks: List<SessionTask>,
    ): ChatOutcome<ChatTurn> =
        callAi { key ->
            remote.chat(sessionId, ChatTurnRequest(message, tasks.map { it.toRequestDto() }), key).toChatTurn()
        }.markResponse()

    /**
     * AI 응답 도착 지점 — [callAi] 안이 아니라 **각 플로우에서** 찍는다: [createSession]도 [callAi]를
     * 타므로 안에 두면 세션 생성 응답까지 이 단계로 잡힌다.
     */
    private fun <T> ChatOutcome<T>.markResponse(): ChatOutcome<T> =
        also { if (it is ChatOutcome.Success) tti.stage(TtiStage.RESPONSE) }

    override suspend fun createSession(): ChatOutcome<String> =
        callAi { key -> remote.createSession(key).sessionId ?: error("missing sessionId") }

    // 유일한 예외→도메인 에러 번역 지점. 취소만은 잡지 않는다([runCatchingCancellable]): 접으면 화면을
    // 떠난 사실이 잔여 버킷으로 분류돼 가짜 non-fatal 리포트와 FAILURE trace로 남는다.
    private suspend fun <T> callAi(block: suspend (String) -> T): ChatOutcome<T> {
        val key = UUID.randomUUID().toString()
        var attempt = 0
        while (true) {
            val r = runCatchingCancellable { block(key) }
            if (r.isSuccess) return ChatOutcome.Success(r.getOrThrow())
            val e = r.exceptionOrNull()!!
            if (isRetriable(e) && attempt < MAX_RETRIES) {
                attempt++
                tti.stage(TtiStage.RETRY, mapOf("attempt" to attempt.toString()))
                delay(RETRY_DELAY_MILLIS * attempt)
                continue
            }
            // 잔여 버킷만 non-fatal로 보고한다(역직렬화·null body·missing sessionId 등) — 오프라인
            // IOException과 구조화된 서버 에러는 예상된 실패라 보고하면 Crashlytics를 채운다.
            if (e !is IOException && e !is HttpResponseException) {
                // 브레드크럼은 상수만 — 변수·예외 메시지·응답 내용을 실으면 리포터가 걷어낸 유출을
                // 브레드크럼으로 다시 연다.
                crashReporter.log("callAi residual failure")
                crashReporter.recordException(e)
            }
            return ChatOutcome.Failure(e.toFailureStatus(), quotaExceeded = e.isQuotaExceeded())
        }
    }

    private fun isRetriable(e: Throwable): Boolean = when (e) {
        is HttpResponseException -> e.rawCode == 503
        is java.net.SocketTimeoutException -> true
        else -> false
    }

    /** 파싱 실패·본문 없음은 false — 할당량 소진이라 단정할 근거가 없으면 "잠시 몰림"으로 다룬다. */
    private fun Throwable.isQuotaExceeded(): Boolean {
        if (this !is HttpResponseException || rawCode != 429) return false
        val body = cause?.message ?: return false
        val title = runCatching { PROBLEM_JSON.decodeFromString(ProblemDto.serializer(), body).title }.getOrNull()
        return title?.trim().equals("Quota exceeded", ignoreCase = true)
    }

    private fun Throwable.toFailureStatus(): HttpResponseStatus? = when (this) {
        is HttpResponseException -> status
        else -> null
    }

    private companion object {
        /** Sibling gap between consecutive committed cards — the schema-wide 1024 gap. */
        const val SORT_ORDER_GAP = 1024L

        const val MAX_RETRIES = 2

        const val RETRY_DELAY_MILLIS = 600L
    }
}

/** 에러 본문 파싱은 피처 소유 — core:network의 `Json`은 성공 응답 계약이라 여기서 건드리지 않는다. */
private val PROBLEM_JSON = Json { ignoreUnknownKeys = true }

private fun ChatRecord.toRows(sessionId: String): List<ChatMessageEntity> =
    messages.mapIndexed { seq, m ->
        ChatMessageEntity(sessionId = sessionId, seq = seq, id = m.id, fromUser = m.fromUser, text = m.text)
    }

private fun List<ChatMessageEntity>.toRecordMessages(): List<ChatRecordMessage> =
    map { ChatRecordMessage(id = it.id, fromUser = it.fromUser, text = it.text) }
