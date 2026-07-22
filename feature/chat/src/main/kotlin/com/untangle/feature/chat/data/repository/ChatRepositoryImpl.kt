package com.untangle.feature.chat.data.repository

import com.untangle.core.analytics.CrashReporter
import com.untangle.core.common.model.TaskStatus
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
import com.untangle.feature.chat.domain.model.OnboardingProgress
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
 * Offline-first [ChatRepository] backed by the Room [TaskDao] (single source of truth), mirroring
 * feature:todo's `TodoRepositoryImpl` structure [#84] on the mobile-agreed `tasks` schema (#95).
 * The [TaskDao] is injected from the Hilt graph provided by core:database; this feature declares
 * `implementation(projects.core.database)` per the module-dependency-contract (features may depend
 * on core:database directly, and only when actually used).
 *
 * This is the chat slice's ACL boundary: the Entity↔domain mapping ([CommittedTask]→[TaskEntity] on
 * write) is confined here, so `TaskEntity` never leaks past `data/repository/`; the column↔domain
 * code mappers live in `data/mapper/TaskMapper.kt`. Per the #95 contract the consuming feature owns
 * **UUID id generation** and **`sort_order` slot claiming** on every insert; the pinned **UTC
 * ISO-8601-ms timestamp stamping** now uses the shared core:common [utcNowIsoMillis] (the per-feature
 * copy was deduplicated in #108). 같은 규칙으로 **배정일(`planned_for`) 스탬프**도 여기서 찍는다
 * (#141): 챗이 만드는 모든 행(담기·쪼개기 대상)은 논리적 오늘([logicalTodayKey], 04:00 경계)에
 * 배정된다 — "지금 하려고 만든 일"이라는 뜻이고, 홈의 오늘 필터가 그 축을 읽는다.
 *
 * The four AI co-planning flows ([dump]/[singleAdd]/[startDecompose]+[continueDecompose]/[suggest],
 * #120) go through the injected [ChatRemoteDataSource] (feature-owned Retrofit service unwrapped via
 * `checkResponse`). This class is their single translation point too: it owns the DTO↔domain ACL
 * (delegated to `ChatDtoMappers.kt`), the per-request `Idempotency-Key`, the bounded retry on transient
 * failures (503 / socket timeout, same key), and the one `runCatching`→[HttpResponseStatus] classification — so no
 * transport type (`HttpResponseException` / DTO) leaks past `data/repository/`.
 */
internal class ChatRepositoryImpl @Inject constructor(
    private val dao: TaskDao,
    private val remote: ChatRemoteDataSource,
    private val crashReporter: CrashReporter,
    private val userPreferences: UserPreferencesDataSource,
) : ChatRepository {

    // ---- 공유 user prefs (#129) ----------------------------------------------------------------
    // core:datastore의 UserPreferencesDataSource(SSOT)에서 온보딩 이름을 읽어(인사말 개인화)
    // 그대로 노출한다 — 이미 String? 도메인 표현이라 별도 번역이 필요 없고, datasource 타입은
    // `data/` 밖으로 새지 않는다(login StoredSession 소비 선례).

    override fun observeUserName(): Flow<String?> = userPreferences.userName

    override suspend fun getSplitTargetTitle(id: String): String? = dao.getTask(id)?.title

    /**
     * 오늘 홈의 1회성 스냅샷 (#148). 홈이 보는 것과 **똑같은 두 스트림**(오늘 배정 최상위 미완료 /
     * 완료)의 현재 값을 [first]로 한 번씩만 떠서 접는다 — 새 쿼리를 만들지 않는 이유가 여기 있다:
     * 진입 정책이 세는 "오늘 할 일 N개"는 홈 카드 개수와 **정의상 같은 수**여야 하므로 소스를
     * 나누면 언젠가 어긋난다.
     *
     * 미완료는 쪼개기 후보로 그대로 쓰이므로 DAO 정렬 순서(중요도 → `sort_order`)를 보존한 채
     * [SavedTodo]로 매핑하고, 완료는 개수만 필요해 세기만 한다.
     */
    override suspend fun homeSnapshot(): HomeSnapshot {
        val today = logicalTodayKey()
        return HomeSnapshot(
            activeTasks = dao.observeActive(today).first().map {
                SavedTodo(id = it.id, title = it.title, estimatedMinutes = it.estimatedMinutes)
            },
            doneCount = dao.observeDone(today).first().size,
        )
    }

    override suspend fun addSplitTarget(title: String): String {
        // Write-first Split (§5 · #117): the user typed the task to split (chip entry), so persist
        // it as a new active top-level todo — it becomes the Split target the subtasks are filed
        // under. This method only does the local Room write; the actual AI decomposition is a
        // separate real backend call the ViewModel makes via [startDecompose] (#120), so there is
        // no remote call here.
        val id = UUID.randomUUID().toString()
        val now = utcNowIsoMillis()
        dao.upsert(
            TaskEntity(
                id = id,
                title = title,
                memo = null,
                importance = null,
                estimatedMinutes = null,
                // 챗에서 만들어진 할 일은 **오늘 하려고** 만든 것이다 (#141) — 배정일을 논리적 오늘
                // (04:00 경계)로 찍어야 홈의 "오늘 배정분" 필터에 바로 뜬다.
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
        // One gap slot for the batch head, then +1024 per item: list order (= run order) is
        // carried by sort_order — the old reliance on ascending autoincrement rowids is retired
        // (#95: UUID PKs have no meaningful order). BrainDump/QuickAdd → top-level (parentId
        // null), Split → children under [parentId]. importance/memo come from the card's detail
        // draft (§0.4 수정, #84 연장; stored as the integer code / plain text), ACTIVE (lowercase
        // canonical) so it lands in the home "할 일" section.
        //
        // #157: due/dueTime/reminder는 AI가 채워 보낸 값을 그대로 기록한다(컬럼은 #95에 이미 있었고
        // UI 노출은 아직 없다 — 마감 축 백로그 #141 유지, D1 "저장만"). sourceExcerpt는
        // **항목별 서버 발췌 우선, 없으면 [rawInput] 폴백**(D2): AI가 지목한 발췌가 항목마다 더
        // 정밀하고(원문 전체가 아니라 그 할 일의 근거 문장), 서버가 주지 않는 경로(쪼개기 단계·구버전
        // 응답)에서는 기존처럼 사용자 입력 원본(비파괴 보존, REQ-AI-0b — 구 `raw` 컬럼)이 실려
        // 회귀가 없다.
        //
        // #131: the pre-generated UUID is echoed back as a [SavedTodo] in insertion order, so the
        // caller can offer the just-saved rows as split-pick candidates / persist them for the
        // onboarding resume without re-querying Room.
        val baseSortOrder = dao.nextSortOrder(parentId)
        val now = utcNowIsoMillis()
        // 배정일 = 논리적 오늘 (#141, 04:00 경계) — 배치 전체가 한 값을 공유해 새벽 경계를 넘나드는
        // 저장에서도 형제들이 갈라지지 않는다. **하위작업(parentId != null)도 동일하게 오늘**로
        // 찍는다: 홈 쿼리는 부모만 필터하므로 화면 동작에는 영향이 없지만, 축에 빈 행(planned_for
        // null)을 남기면 나중에 "배정된 날" 기준으로 훑을 때 하위만 누락된다.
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

    // ---- 온보딩 챗 stage (#131) ----------------------------------------------------------------
    // 온보딩 진행 상태의 SSOT는 공유 user prefs(onboardingSavedTaskIds / onboardingChatDone,
    // core:datastore §3-A) + Room이다 — transcript를 저장/복원하지 않고, 진입 때마다 이 stage를
    // 재조회해 대화를 재구성한다(단일 경로).

    override suspend fun onboardingProgress(): OnboardingProgress {
        val ids = userPreferences.onboardingSavedTaskIds.first()
        if (ids.isEmpty()) return OnboardingProgress.NotStarted
        // 저장 순서 그대로 각 id를 단건 조회(#84 seam)로 복원 — soft-delete/유실된 행은 떨군다.
        val alive = ids.mapNotNull { id ->
            dao.getTask(id)?.let { SavedTodo(id = it.id, title = it.title, estimatedMinutes = it.estimatedMinutes) }
        }
        if (alive.isEmpty()) {
            // 전부 소실: stale 마커를 지우고 처음부터 다시 시작한다.
            userPreferences.clearOnboardingSavedTaskIds()
            return OnboardingProgress.NotStarted
        }
        return OnboardingProgress.TasksSaved(alive)
    }

    override suspend fun markOnboardingTasksSaved(ids: List<String>) {
        userPreferences.setOnboardingSavedTaskIds(ids)
    }

    override suspend fun setOnboardingChatDone() {
        // done 기록 + 중간 stage 마커 클리어 — 이후 onboardingProgress()는 NotStarted를 돌려주지만
        // 게이트(onboardingChatDone)가 온보딩 챗 자체를 다시 열지 않는다.
        userPreferences.setOnboardingChatDone()
        userPreferences.clearOnboardingSavedTaskIds()
    }

    // ---- AI co-planning [#120] ----------------------------------------------------------------
    // Each flow calls [callAi] (fresh Idempotency-Key + bounded retry + single error translation);
    // dump/single-add/suggest need a session first ([withSession]), decompose creates its own.

    override suspend fun dump(text: String): ChatOutcome<DumpResult> = withSession { sid ->
        callAi { key -> remote.dump(sid, DumpRequest(text, existingTitles(), clientNow()), key).toDumpResult(sid) }
    }

    override suspend fun singleAdd(text: String): ChatOutcome<SingleAddResult> = withSession { sid ->
        callAi { key -> remote.singleAdd(sid, SingleAddRequest(text, clientNow()), key).toSingleAddResult(sid) }
    }

    override suspend fun startDecompose(title: String, instruction: String?): ChatOutcome<DecomposeResult> =
        callAi { key -> remote.startDecompose(DecomposeStartRequest(DecomposeTargetDto(title), instruction), key).toDecomposeResult() }

    override suspend fun continueDecompose(sessionId: String, message: String): ChatOutcome<DecomposeResult> =
        callAi { key -> remote.continueDecompose(sessionId, DecomposeMessageRequest(message), key).toDecomposeResult() }

    override suspend fun suggest(situation: String): ChatOutcome<SuggestResult> = withSession { sid ->
        callAi { key -> remote.suggest(sid, SuggestRequest(situation, todayTaskDtos()), key).toSuggestResult(sid) }
    }

    /** Create a session, then run [block] with its id — propagating a session-create failure verbatim. */
    private suspend fun <T> withSession(block: suspend (String) -> ChatOutcome<T>): ChatOutcome<T> =
        when (val s = createSession()) {
            is ChatOutcome.Success -> block(s.value)
            is ChatOutcome.Failure -> s
        }

    private suspend fun createSession(): ChatOutcome<String> =
        callAi { key -> remote.createSession(key).sessionId ?: error("missing sessionId") }

    /**
     * The single AI-call wrapper: allocates one `Idempotency-Key` (reused across retries so a retried
     * request is deduplicated server-side), runs [block], and on a **retriable** failure (503 / socket
     * timeout) retries up to [MAX_RETRIES] with linear backoff. Any terminal failure is classified by
     * its HTTP status here (the only `runCatching`/error-translation point) — no per-feature error enum.
     */
    private suspend fun <T> callAi(block: suspend (String) -> T): ChatOutcome<T> {
        val key = UUID.randomUUID().toString()
        var attempt = 0
        while (true) {
            val r = runCatching { block(key) }
            if (r.isSuccess) return ChatOutcome.Success(r.getOrThrow())
            val e = r.exceptionOrNull()!!
            if (isRetriable(e) && attempt < MAX_RETRIES) {
                attempt++
                delay(RETRY_DELAY_MILLIS * attempt)
                continue
            }
            // Non-fatal report: only genuinely unexpected terminal failures. Routine offline
            // (IOException — includes the socket timeout retried above) and structured server
            // errors (HttpResponseException, already classified by toFailureStatus below) are
            // expected — reporting them would flood Crashlytics with noise. The residual bucket
            // (deserialization, null body, the missing-sessionId error, programming errors) is
            // what we want remote visibility on.
            if (e !is IOException && e !is HttpResponseException) {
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

    /**
     * Transport exception → the coarse [HttpResponseStatus] (`null` = offline / transport failure, no
     * HTTP response). The single classification point — the ViewModel maps the status to a message.
     */
    private fun Throwable.toFailureStatus(): HttpResponseStatus? = when (this) {
        is HttpResponseException -> status
        else -> null // IOException (offline) / deserialization / other — no HTTP status
    }

    /** Local wall-clock ISO-8601 with offset (the `clientNow` the dump/single-add endpoints expect). */
    private fun clientNow(): String = java.time.OffsetDateTime.now().toString()

    /**
     * Active todo titles for de-duplication in a dump request (capped so the payload stays bounded).
     *
     * #141 오늘 축 적용 — **오늘 배정분**([logicalTodayKey])만 본다: 어제 남은 항목은 Revisit CTA가
     * 보관 처리하므로 오늘 새로 쏟아낸 일과 겹칠 이유가 없다(전체를 보내면 이미 정리된 옛 제목까지
     * 중복으로 걸러진다).
     */
    private suspend fun existingTitles(): List<String> =
        dao.observeActive(logicalTodayKey()).first().map { it.title }.take(200)

    /**
     * Today's tasks (active + done) for a WhatNow suggest request.
     *
     * #141 오늘 축 적용 — 이름 그대로 **오늘 배정분**([logicalTodayKey])만 보낸다(그동안은 "오늘"
     * 축이 없어 전체를 보내고 있었다).
     */
    private suspend fun todayTaskDtos(): List<TodayTaskDto> {
        val today = logicalTodayKey()
        return dao.observeActive(today).first().map { it.toTodayTaskDto(done = false) } +
            dao.observeDone(today).first().map { it.toTodayTaskDto(done = true) }
    }

    private companion object {
        /** Sibling gap between consecutive committed cards — the schema-wide 1024 gap (#95). */
        const val SORT_ORDER_GAP = 1024L

        /** Max automatic retries for a retriable AI failure (503 / socket timeout), same Idempotency-Key. */
        const val MAX_RETRIES = 2

        /** Base backoff (ms) between retries — multiplied by the attempt number (linear). */
        const val RETRY_DELAY_MILLIS = 600L
    }
}
