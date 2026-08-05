package com.untangle.feature.chat.data.repository

import com.untangle.core.analytics.crash.api.CrashReporter
import com.untangle.core.analytics.tti.TtiStage
import com.untangle.core.analytics.tti.TtiTracker
import com.untangle.core.common.model.TaskStatus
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
import com.untangle.feature.chat.data.remote.dto.DecomposeMessageRequest
import com.untangle.feature.chat.data.remote.dto.DecomposeStartRequest
import com.untangle.feature.chat.data.remote.dto.DecomposeTargetDto
import com.untangle.feature.chat.data.remote.dto.DumpRequest
import com.untangle.feature.chat.data.remote.dto.SingleAddRequest
import com.untangle.feature.chat.data.remote.dto.SuggestRequest
import com.untangle.feature.chat.data.remote.dto.TodayTaskDto
import com.untangle.feature.chat.data.remote.dto.toDecomposeResult
import com.untangle.feature.chat.data.remote.dto.toDumpResult
import com.untangle.feature.chat.data.remote.dto.toSingleAddResult
import com.untangle.feature.chat.data.remote.dto.toSuggestResult
import com.untangle.feature.chat.data.remote.dto.toTodayTaskDto
import com.untangle.feature.chat.domain.model.ChatOutcome
import com.untangle.feature.chat.domain.model.CommittedTask
import com.untangle.feature.chat.domain.model.DecomposeResult
import com.untangle.feature.chat.domain.model.DumpResult
import com.untangle.feature.chat.domain.model.HomeSnapshot
import com.untangle.feature.chat.domain.model.SavedTodo
import com.untangle.feature.chat.domain.model.SingleAddResult
import com.untangle.feature.chat.domain.model.SuggestResult
import com.untangle.feature.chat.domain.repository.ChatRepository
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import java.io.IOException
import java.util.UUID
import javax.inject.Inject

/**
 * Offline-first [ChatRepository] over the Room [TaskDao] (SSOT). 이 경계에서 끝나는 것: Entity↔domain
 * ACL(`data/mapper/TaskMapper.kt`) · UUID 발급 · 시각 스탬프([utcNowIsoMillis]) · `sort_order` 슬롯 ·
 * 배정일 `planned_for` 스탬프([logicalTodayKey], 04:00 경계 — 홈의 오늘 필터가 읽는 축). AI 4종은
 * [ChatRemoteDataSource] 경유, [callAi]가 유일한 번역 지점 — 전송 타입은 여기를 넘지 않는다.
 * TTI 단계는 trace 이름 없는 [TtiTracker.stage] 오버로드로만 찍는다 — 이 계층은 trace 이름을 모르고
 * 추적을 여는 쪽(presentation)의 가장 최근 열린 추적에 귀속된다.
 * 모듈 경계 정본: feature/chat/CLAUDE.md; behaviour pinned by ChatRepositoryImplTest.
 */
internal class ChatRepositoryImpl @Inject constructor(
    private val dao: TaskDao,
    private val remote: ChatRemoteDataSource,
    private val crashReporter: CrashReporter,
    private val userPreferences: UserPreferencesDataSource,
    private val tti: TtiTracker,
) : ChatRepository {

    // ---- 공유 user prefs ----------------------------------------------------------------------

    override fun observeUserName(): Flow<String?> = userPreferences.userName

    override suspend fun getSplitTargetTitle(id: String): String? = dao.getTask(id)?.title

    // 홈이 보는 **똑같은 두 스트림**의 [first]를 접는다 — 진입 정책이 세는 "오늘 N개"는 홈 카드
    // 개수와 정의상 같은 수여야 하므로 쿼리를 나누면 어긋난다.
    override suspend fun homeSnapshot(): HomeSnapshot {
        val today = logicalTodayKey()
        // 후보별 하위 개수는 전체 하위 스트림 한 번을 접어 센다 — 후보마다 조회하면 같은 표를 N번 읽는다.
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

    override suspend fun addSplitTarget(title: String): String? {
        // 정원 검사는 저장 직전 DB 기준 — presentation 스냅샷을 믿으면 대화 도중 늘어난 수를 놓친다.
        if (homeSnapshot().isFull) return null
        // Write-first Split: 입력된 제목을 새 활성 최상위 할일로 저장만 한다(하위 항목이 이 밑에
        // 담긴다) — AI 분해는 ViewModel이 [startDecompose]로 따로 호출, 여기엔 원격 호출이 없다.
        val id = UUID.randomUUID().toString()
        val now = utcNowIsoMillis()
        dao.upsert(
            TaskEntity(
                id = id,
                title = title,
                memo = null,
                importance = null,
                estimatedMinutes = null,
                // 배정일을 논리적 오늘로 찍어야 홈의 "오늘 배정분" 필터에 바로 뜬다.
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
        // 리스트 순서(=실행 순서)는 sort_order gap 슬롯이 싣는다(UUID PK에는 순서가 없다);
        // sourceExcerpt = 항목별 서버 발췌 ?: rawInput(비파괴 원문 보존, REQ-AI-0b) — 둘 다
        // ChatRepositoryImplTest가 고정.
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

    // ---- 온보딩 챗 진입 기록 -------------------------------------------------------------------

    override suspend fun setOnboardingChatDone() {
        userPreferences.setOnboardingChatDone()
    }

    // ---- AI co-planning -----------------------------------------------------------------------
    // Each flow calls [callAi]; dump/single-add/suggest need a session first ([withSession]),
    // decompose creates its own.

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

    /** 세션 생성 후 그 id로 [block] 실행 — 세션 생성 실패는 그대로 전파. */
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

    private suspend fun createSession(): ChatOutcome<String> =
        callAi { key -> remote.createSession(key).sessionId ?: error("missing sessionId") }

    // 유일한 예외→도메인 에러 번역 지점(per-feature error enum 없음) — Idempotency-Key 재사용·재시도
    // 규칙은 ChatRepositoryImplTest가 고정. 취소만은 잡지 않는다([runCatchingCancellable]): 접으면
    // 화면을 떠난 사실이 잔여 버킷으로 분류되어 가짜 non-fatal 리포트와 FAILURE trace로 남는다.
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
            // Non-fatal report: residual bucket only (deserialization, null body, missing
            // sessionId, programming errors). Routine offline (IOException) and structured server
            // errors (HttpResponseException) are expected — reporting them floods Crashlytics.
            if (e !is IOException && e !is HttpResponseException) {
                // 브레드크럼은 상수만 — 변수·예외 메시지·응답 내용을 실으면 리포터가 걷어낸 유출을
                // 브레드크럼으로 다시 연다.
                crashReporter.log("callAi residual failure")
                crashReporter.recordException(e)
            }
            return ChatOutcome.Failure(e.toFailureStatus())
        }
    }

    private fun isRetriable(e: Throwable): Boolean = when (e) {
        is HttpResponseException -> e.rawCode == 503
        is java.net.SocketTimeoutException -> true
        else -> false
    }

    private fun Throwable.toFailureStatus(): HttpResponseStatus? = when (this) {
        is HttpResponseException -> status
        else -> null // IOException (offline) / deserialization / other — no HTTP status
    }

    /** Local wall-clock ISO-8601 with offset (the `clientNow` the dump/single-add endpoints expect). */
    private fun clientNow(): String = java.time.OffsetDateTime.now().toString()

    /** Dump de-dup용 활성 제목(payload cap) — 오늘 배정분만: 전체를 보내면 Revisit가 정리한 옛 제목까지 걸러진다. */
    private suspend fun existingTitles(): List<String> =
        dao.observeActive(logicalTodayKey()).first().map { it.title }.take(200)

    /** WhatNow suggest 요청용 오늘 배정분(active + done). */
    private suspend fun todayTaskDtos(): List<TodayTaskDto> {
        val today = logicalTodayKey()
        return dao.observeActive(today).first().map { it.toTodayTaskDto(done = false) } +
            dao.observeDone(today).first().map { it.toTodayTaskDto(done = true) }
    }

    private companion object {
        /** Sibling gap between consecutive committed cards — the schema-wide 1024 gap. */
        const val SORT_ORDER_GAP = 1024L

        /** Max automatic retries for a retriable AI failure (503 / socket timeout), same Idempotency-Key. */
        const val MAX_RETRIES = 2

        /** Base backoff (ms) between retries — multiplied by the attempt number (linear). */
        const val RETRY_DELAY_MILLIS = 600L
    }
}
