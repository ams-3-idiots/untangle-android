package com.untangle.feature.onboarding.data.repository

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
import com.untangle.feature.onboarding.data.mapper.toCode
import com.untangle.feature.onboarding.data.remote.datasource.ChatRemoteDataSource
import com.untangle.feature.onboarding.data.remote.dto.ChatTurnRequest
import com.untangle.feature.onboarding.data.remote.dto.ProblemDto
import com.untangle.feature.onboarding.data.remote.dto.toChatTurn
import com.untangle.feature.onboarding.domain.model.ChatOutcome
import com.untangle.feature.onboarding.domain.model.CreatedTask
import com.untangle.feature.onboarding.domain.model.ChatTurn
import com.untangle.feature.onboarding.domain.model.SessionTurn
import com.untangle.feature.onboarding.domain.model.Task
import com.untangle.feature.onboarding.domain.model.TaskStatus
import com.untangle.feature.onboarding.domain.repository.OnboardingRepository
import kotlinx.coroutines.delay
import kotlinx.serialization.json.Json
import java.io.IOException
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton

// @Singleton이 서버 세션을 프로세스 수명으로 붙든다 — 스코프를 빼면 시트가 다시 뜰 때마다 세션을 새로 연다.
@Singleton
internal class OnboardingRepositoryImpl @Inject constructor(
    private val dao: TaskDao,
    private val remote: ChatRemoteDataSource,
    private val crashReporter: CrashReporter,
    private val userPreferences: UserPreferencesDataSource,
    private val tti: TtiTracker,
    private val transactions: TransactionRunner,
) : OnboardingRepository {

    private var currentSessionId: String? = null

    override suspend fun send(text: String): ChatOutcome<SessionTurn> =
        sendInSession(text, recoverExpiry = true)

    private suspend fun sendInSession(text: String, recoverExpiry: Boolean): ChatOutcome<SessionTurn> {
        val id = currentSessionId ?: when (val opened = createSession()) {
            is ChatOutcome.Success -> opened.value.also { currentSessionId = it }
            is ChatOutcome.Failure -> return opened
        }
        return when (val outcome = chat(id, text)) {
            is ChatOutcome.Success -> ChatOutcome.Success(SessionTurn(id, outcome.value))
            is ChatOutcome.Failure -> {
                if (outcome.status != HttpResponseStatus.NotFound) return outcome
                currentSessionId = null
                if (recoverExpiry) sendInSession(text, recoverExpiry = false) else outcome
            }
        }
    }

    override suspend fun applyTurn(sessionId: String, received: List<Task>): List<CreatedTask> = transactions.run {
        // 두 시각 모두 턴당 1회 — 항목마다 계산하면 04:00 경계를 걸친 반영에서 형제가 다른 날로 갈린다.
        val now = utcNowIsoMillis()
        val today = logicalTodayKey()
        val createdTasks = mutableListOf<CreatedTask>()

        /**
         * 하위 단계는 [plan]이 null이다(소요 시간·알림 축이 없다) — 새 행은 비워 두고 기존 행의 값은 덮지 않는다.
         *
         * @return 반영했으면 true, 건너뛰었으면 false(하위도 손대지 않는다).
         */
        suspend fun applyNode(
            id: String,
            title: String,
            description: String?,
            parentId: String?,
            sortOrder: Long,
            plan: Task?,
        ): Boolean {
            val existing = dao.getTask(id)
            when {
                existing == null -> {
                    val entity = TaskEntity(
                        id = id,
                        title = title,
                        memo = description?.ifBlank { null },
                        estimatedMinutes = plan?.estimatedMinutes,
                        remindAt = plan?.remindAt,
                        plannedFor = today,
                        status = TaskStatus.ACTIVE.toCode(),
                        parentId = parentId,
                        sortOrder = sortOrder,
                        // 새 항목만 출처를 남긴다 — 기존 행의 source_session_id는 첫 출처가 정본이다.
                        sourceSessionId = sessionId,
                        createdAt = now,
                        updatedAt = now,
                    )
                    if (dao.insertIfAbsent(entity) == -1L) return false
                    createdTasks += CreatedTask(
                        id = entity.id,
                        parentId = entity.parentId,
                        titleLength = entity.title.length,
                        memoLength = entity.memo?.length ?: 0,
                        estimatedMinutes = entity.estimatedMinutes,
                    )
                }
                existing.status != TaskStatus.ACTIVE.toCode() -> return false
                else -> dao.updateSnapshot(
                    id = id,
                    title = title,
                    // 하위 단계엔 설명 축이 없다
                    memo = if (description == null) existing.memo else description.ifBlank { null },
                    estimatedMinutes = if (plan == null) existing.estimatedMinutes else plan.estimatedMinutes,
                    remindAt = if (plan == null) existing.remindAt else plan.remindAt,
                    sortOrder = sortOrder,
                    updatedAt = now,
                )
            }
            return true
        }

        received.forEachIndexed { index, task ->
            val applied = applyNode(
                id = task.id,
                title = task.title,
                description = task.description,
                parentId = null,
                sortOrder = (index + 1) * SORT_ORDER_GAP,
                plan = task,
            )
            if (!applied) return@forEachIndexed

            task.subtasks.forEachIndexed { subIndex, subtask ->
                applyNode(
                    id = subtask.id,
                    title = subtask.title,
                    description = null,
                    parentId = task.id,
                    sortOrder = (subIndex + 1) * SORT_ORDER_GAP,
                    plan = null,
                )
            }
        }
        createdTasks
    }

    override suspend fun setOnboardingChatDone() {
        userPreferences.setOnboardingChatDone()
    }

    private suspend fun chat(sessionId: String, message: String): ChatOutcome<ChatTurn> =
        callAi { key -> remote.chat(sessionId, ChatTurnRequest(message, emptyList()), key).toChatTurn() }
            .markResponse()

    // AI 응답 도착 지점 — [callAi] 안에 두면 [createSession] 응답까지 이 단계로 잡힌다.
    private fun <T> ChatOutcome<T>.markResponse(): ChatOutcome<T> =
        also { if (it is ChatOutcome.Success) tti.stage(TtiStage.RESPONSE) }

    private suspend fun createSession(): ChatOutcome<String> =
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
        is HttpResponseException -> e.status == HttpResponseStatus.ServiceUnavailable
        is java.net.SocketTimeoutException -> true
        else -> false
    }

    // 파싱 실패·본문 없음은 false — 할당량 소진이라 단정할 근거가 없으면 "잠시 몰림"으로 다룬다.
    private fun Throwable.isQuotaExceeded(): Boolean {
        if (this !is HttpResponseException || status != HttpResponseStatus.TooManyRequests) return false
        val body = cause?.message ?: return false
        val title = runCatching { PROBLEM_JSON.decodeFromString(ProblemDto.serializer(), body).title }.getOrNull()
        return title?.trim().equals("Quota exceeded", ignoreCase = true)
    }

    private fun Throwable.toFailureStatus(): HttpResponseStatus? = when (this) {
        is HttpResponseException -> status
        else -> null
    }

    private companion object {
        // 스키마 전역 형제 정렬 간격.
        const val SORT_ORDER_GAP = 1024L

        const val MAX_RETRIES = 2

        const val RETRY_DELAY_MILLIS = 600L
    }
}

// 에러 본문 파싱은 피처 소유 — core:network의 `Json`은 성공 응답 계약이라 여기서 건드리지 않는다.
private val PROBLEM_JSON = Json { ignoreUnknownKeys = true }
