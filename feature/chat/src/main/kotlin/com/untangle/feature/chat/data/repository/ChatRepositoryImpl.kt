package com.untangle.feature.chat.data.repository

import com.untangle.core.analytics.crash.api.CrashReporter
import com.untangle.core.analytics.tti.TtiStage
import com.untangle.core.analytics.tti.TtiTracker
import com.untangle.core.common.result.runCatchingCancellable
import com.untangle.core.common.time.logicalTodayKey
import com.untangle.core.common.time.utcNowIsoMillis
import com.untangle.core.database.dao.TaskDao
import com.untangle.core.database.model.TaskEntity
import com.untangle.core.datastore.user.UserPreferencesDataSource
import com.untangle.core.network.error.HttpResponseException
import com.untangle.core.network.error.HttpResponseStatus
import com.untangle.feature.chat.data.mapper.toCode
import com.untangle.feature.chat.data.remote.datasource.ChatRemoteDataSource
import com.untangle.feature.chat.data.remote.dto.ChatTurnRequest
import com.untangle.feature.chat.data.remote.dto.DecomposeMessageRequest
import com.untangle.feature.chat.data.remote.dto.DecomposeStartRequest
import com.untangle.feature.chat.data.remote.dto.DecomposeTargetDto
import com.untangle.feature.chat.data.remote.dto.DumpRequest
import com.untangle.feature.chat.data.remote.dto.ProblemDto
import com.untangle.feature.chat.data.remote.dto.SingleAddRequest
import com.untangle.feature.chat.data.remote.dto.SuggestRequest
import com.untangle.feature.chat.data.remote.dto.TodayTaskDto
import com.untangle.feature.chat.data.remote.dto.toChatTurn
import com.untangle.feature.chat.data.remote.dto.toDecomposeResult
import com.untangle.feature.chat.data.remote.dto.toDumpResult
import com.untangle.feature.chat.data.remote.dto.toRequestDto
import com.untangle.feature.chat.data.remote.dto.toSingleAddResult
import com.untangle.feature.chat.data.remote.dto.toSuggestResult
import com.untangle.feature.chat.data.remote.dto.toTodayTaskDto
import com.untangle.feature.chat.domain.model.ChatOutcome
import com.untangle.feature.chat.domain.model.ChatTurn
import com.untangle.feature.chat.domain.model.CommittedTask
import com.untangle.feature.chat.domain.model.DecomposeResult
import com.untangle.feature.chat.domain.model.DumpResult
import com.untangle.feature.chat.domain.model.HomeSnapshot
import com.untangle.feature.chat.domain.model.SavedTodo
import com.untangle.feature.chat.domain.model.SessionTaskInput
import com.untangle.feature.chat.domain.model.SingleAddResult
import com.untangle.feature.chat.domain.model.SuggestResult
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
) : ChatRepository {


    override fun observeUserName(): Flow<String?> = userPreferences.userName

    override suspend fun getSplitTargetTitle(id: String): String? = dao.getTask(id)?.title

    // 홈이 보는 **똑같은 두 스트림**의 [first]를 접는다 — 진입 정책이 세는 "오늘 N개"는 홈 카드
    // 개수와 정의상 같은 수여야 하므로 쿼리를 나누면 어긋난다.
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

    override suspend fun addSplitTarget(title: String): String {
        val id = UUID.randomUUID().toString()
        val now = utcNowIsoMillis()
        dao.upsert(
            TaskEntity(
                id = id,
                title = title,
                memo = null,
                importance = null,
                estimatedMinutes = null,
                plannedFor = logicalTodayKey(),
                sourceExcerpt = null,
                status = TaskStatus.ACTIVE.toCode(),
                parentId = null,
                sortOrder = dao.nextSortOrder(null),
                createdAt = now,
                updatedAt = now,
            ),
        )
        return id
    }

    override suspend fun commit(
        items: List<CommittedTask>,
        parentId: String?,
        rawInput: String?,
    ): List<SavedTodo> {
        // 리스트 순서(=실행 순서)는 sort_order gap 슬롯이 싣는다 — UUID PK에는 순서가 없다.
        val baseSortOrder = dao.nextSortOrder(parentId)
        val now = utcNowIsoMillis()
        // 배정일 = 논리적 오늘, **배치당 1회 계산** — 항목마다 부르면 04:00 경계를 걸친 저장에서
        // 형제가 다른 날로 갈린다. 하위작업도 오늘로: null 행을 남기면 "배정된 날" 조회에서 하위만 누락된다.
        val today = logicalTodayKey()
        return items.mapIndexed { index, item ->
            val id = UUID.randomUUID().toString()
            dao.upsert(
                TaskEntity(
                    id = id,
                    title = item.title,
                    memo = item.memo,
                    importance = item.importance.toCode(),
                    estimatedMinutes = item.estimatedMinutes,
                    dueDate = item.dueDate,
                    dueTime = item.dueTime,
                    reminderMinutesBefore = item.reminderMinutesBefore,
                    plannedFor = today,
                    sourceExcerpt = item.sourceExcerpt ?: rawInput,
                    status = TaskStatus.ACTIVE.toCode(),
                    parentId = parentId,
                    sortOrder = baseSortOrder + index * SORT_ORDER_GAP,
                    createdAt = now,
                    updatedAt = now,
                ),
            )
            SavedTodo(id = id, title = item.title, estimatedMinutes = item.estimatedMinutes)
        }
    }


    override suspend fun setOnboardingChatDone() {
        userPreferences.setOnboardingChatDone()
    }


    override suspend fun chat(
        sessionId: String,
        message: String,
        tasks: List<SessionTaskInput>,
    ): ChatOutcome<ChatTurn> =
        callAi { key ->
            remote.chat(sessionId, ChatTurnRequest(message, tasks.map { it.toRequestDto() }), key).toChatTurn()
        }.markResponse()

    override suspend fun dump(text: String): ChatOutcome<DumpResult> = withSession { sid ->
        callAi { key -> remote.dump(sid, DumpRequest(text, existingTitles(), clientNow()), key).toDumpResult(sid) }
            .markResponse()
    }

    override suspend fun singleAdd(text: String): ChatOutcome<SingleAddResult> = withSession { sid ->
        callAi { key -> remote.singleAdd(sid, SingleAddRequest(text, clientNow()), key).toSingleAddResult(sid) }
            .markResponse()
    }

    override suspend fun startDecompose(title: String, instruction: String?): ChatOutcome<DecomposeResult> =
        callAi { key -> remote.startDecompose(DecomposeStartRequest(DecomposeTargetDto(title), instruction), key).toDecomposeResult() }
            .markResponse()

    override suspend fun continueDecompose(sessionId: String, message: String): ChatOutcome<DecomposeResult> =
        callAi { key -> remote.continueDecompose(sessionId, DecomposeMessageRequest(message), key).toDecomposeResult() }
            .markResponse()

    override suspend fun suggest(situation: String): ChatOutcome<SuggestResult> = withSession { sid ->
        callAi { key -> remote.suggest(sid, SuggestRequest(situation, todayTaskDtos()), key).toSuggestResult(sid) }
            .markResponse()
    }

    private suspend fun <T> withSession(block: suspend (String) -> ChatOutcome<T>): ChatOutcome<T> =
        when (val s = createSession()) {
            is ChatOutcome.Success -> {
                tti.stage(TtiStage.SESSION_READY)
                block(s.value)
            }
            is ChatOutcome.Failure -> s
        }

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

    /** Local wall-clock ISO-8601 with offset (the `clientNow` the dump/single-add endpoints expect). */
    private fun clientNow(): String = java.time.OffsetDateTime.now().toString()

    /** Dump de-dup용 활성 제목(payload cap) — 오늘 배정분만: 전체를 보내면 Revisit가 정리한 옛 제목까지 걸러진다. */
    private suspend fun existingTitles(): List<String> =
        dao.observeActive(logicalTodayKey()).first().map { it.title }.take(200)

    private suspend fun todayTaskDtos(): List<TodayTaskDto> {
        val today = logicalTodayKey()
        return dao.observeActive(today).first().map { it.toTodayTaskDto(done = false) } +
            dao.observeDone(today).first().map { it.toTodayTaskDto(done = true) }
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
