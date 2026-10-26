package com.untangle.feature.chat.data.repository

import com.untangle.core.analytics.crash.api.CrashReporter
import com.untangle.core.analytics.tti.TtiStage
import com.untangle.core.analytics.tti.TtiTracker
import com.untangle.core.common.result.runCatchingCancellable
import com.untangle.core.common.time.logicalToday
import com.untangle.core.common.time.logicalTodayKey
import com.untangle.core.common.time.utcNowIsoMillis
import com.untangle.core.database.TaskFlusher
import com.untangle.core.database.TransactionRunner
import com.untangle.core.database.retryOnError
import com.untangle.core.database.dao.TaskDao
import com.untangle.core.database.model.TaskEntity
import com.untangle.core.network.error.HttpResponseException
import com.untangle.core.network.error.HttpResponseStatus
import com.untangle.feature.chat.data.local.ChatConversationDao
import com.untangle.feature.chat.data.local.ChatMessageEntity
import com.untangle.feature.chat.data.local.ChatPointerEntity
import com.untangle.feature.chat.data.local.ChatProposalResultEntity
import com.untangle.feature.chat.data.mapper.toCode
import com.untangle.feature.chat.data.remote.datasource.ChatRemoteDataSource
import com.untangle.feature.chat.data.remote.dto.ChatTurnRequest
import com.untangle.feature.chat.data.remote.dto.ProblemDto
import com.untangle.feature.chat.data.remote.dto.ProposalResultRequestDto
import com.untangle.feature.chat.data.remote.dto.TaskRequestDto
import com.untangle.feature.chat.data.remote.dto.toChatTurn
import com.untangle.feature.chat.data.remote.dto.toRequestDto
import com.untangle.feature.chat.domain.model.ChatOutcome
import com.untangle.feature.chat.domain.model.CreatedTask
import com.untangle.feature.chat.domain.model.ChatTurn
import com.untangle.feature.chat.domain.model.ProposalApplication
import com.untangle.feature.chat.domain.model.ProposalChange
import com.untangle.feature.chat.domain.model.ProposalResult
import com.untangle.feature.chat.domain.model.QuestionAnswer
import com.untangle.feature.chat.domain.model.SessionHistoryWindow
import com.untangle.feature.chat.domain.model.StoredMessage
import com.untangle.feature.chat.domain.model.StoredRow
import com.untangle.feature.chat.domain.model.Subtask
import com.untangle.feature.chat.domain.model.Task
import com.untangle.feature.chat.domain.model.TaskPlacement
import com.untangle.feature.chat.domain.model.TaskProposal
import com.untangle.feature.chat.domain.model.TaskStatus
import com.untangle.feature.chat.domain.model.toPlannedDateOrNull
import com.untangle.feature.chat.domain.repository.ChatRepository
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.serialization.json.Json
import java.io.IOException
import java.time.LocalDate
import java.time.OffsetDateTime
import java.time.temporal.ChronoUnit
import java.util.UUID
import javax.inject.Inject
import kotlin.math.abs
import kotlin.time.Duration.Companion.seconds

// todo taskDao , ,chatRemoteDataSource-> chatDataSource ,conversation -> conversationDao 라고 이름 수정
internal class ChatRepositoryImpl @Inject constructor(
    private val dao: TaskDao,
    private val remote: ChatRemoteDataSource,
    private val crashReporter: CrashReporter,
    private val tti: TtiTracker,
    private val transactions: TransactionRunner,
    private val conversations: ChatConversationDao,
    private val taskFlusher: TaskFlusher,
) : ChatRepository {


    // 샘플은 세션 목록에 없으므로 쪼개기 요청의 대상도 될 수 없다.
    override suspend fun getSplitTargetTitle(id: String): String? =
        dao.getTask(id)?.takeUnless { it.isSample }?.title

    override suspend fun getPlacement(id: String): TaskPlacement? =
        dao.getTask(id)
            ?.takeIf { it.status == TaskStatus.ACTIVE.toCode() }
            ?.let { TaskPlacement(it.plannedFor, it.plannedTime, it.estimatedMinutes) }

    override suspend fun sessionTasks(targetId: String?, referencedIds: List<String>): List<Task> {
        val today = logicalToday()
        val dated = loadToday(today, limit = SERVER_TASK_LIMIT)
        val undated = loadUndated(limit = SCHEDULE_FILL_LIMIT - dated.size)
        val room = SCHEDULE_FILL_LIMIT - dated.size - undated.size
        val listed = if (room > 0) dated + undated + loadSchedule(today, room) else dated + undated
        val listedIds = listed.map { it.id }.toSet()
        // 쪼갤 대상이 빠지면 AI는 제목만 받고 그 할 일을 모른다. 토큰의 할 일이 빠지면 서버가 토큰을 글로 읽는다.
        val target = targetId?.takeUnless { it in listedIds }?.let { dao.getTask(it) }
            ?.takeIf { it.parentId == null && it.status == TaskStatus.ACTIVE.toCode() && !it.isSample }
        val referenced = referencedIds.distinct()
            .filter { it !in listedIds && it != target?.id }
            .mapNotNull { dao.getTask(it)?.takeUnless { row -> row.isSample } }
        val pinned = (listOfNotNull(target) + referenced).map { it.toSessionTask(plannedFor = it.plannedFor) }
        if (pinned.isEmpty()) return listed
        val keepIds = referencedIds.toSet()
        val dropped = listed.filter { it.id !in keepIds }
            .takeLast((listed.size + pinned.size - SERVER_TASK_LIMIT).coerceAtLeast(0))
            .map { it.id }
            .toSet()
        return listed.filter { it.id !in dropped } + pinned
    }

    override fun observeTaskTitles(ids: List<String>): Flow<Map<String, String>> =
        if (ids.isEmpty()) {
            flowOf(emptyMap())
        } else {
            // 말풍선 토큰이 쌓이면 id가 SQLite 바인딩 변수 상한(API 30 이하 999개)을 넘을 수 있어 나눠 관찰한다.
            combine(ids.chunked(TITLE_QUERY_CHUNK).map(dao::observeTasksAmong)) { chunks -> chunks.flatMap { it } }
                .retryOnError(crashReporter::recordException)
                .map { rows -> rows.associate { it.id to it.title } }
                .distinctUntilChanged()
        }

    override suspend fun splitTargetTasks(): List<Task> =
        loadToday(logicalToday(), limit = Int.MAX_VALUE) + loadUndated(limit = Int.MAX_VALUE)

    // 샘플은 AI가 사용자 일로 보고 고치거나 쪼갤 수 있어 뺀다.
    private suspend fun loadToday(today: LocalDate, limit: Int): List<Task> {
        val key = today.toString()
        return dao.getTasksPlannedFor(key)
            .filter { it.status == TaskStatus.ACTIVE.toCode() && !it.isSample }
            .take(limit)
            .map { it.toSessionTask(plannedFor = key) }
    }

    // 날짜 없는 행은 AI에 plannedFor null(투두리스트 항목)로 실린다.
    private suspend fun loadUndated(limit: Int): List<Task> {
        if (limit <= 0) return emptyList()
        return dao.getActiveUndatedParents()
            .take(limit)
            .map { it.toSessionTask(plannedFor = null) }
    }

    // 가까운 날 먼저, 같은 거리면 미래가 먼저, 같은 날은 시각 오름차순(없으면 뒤)·정렬순이다.
    private suspend fun loadSchedule(today: LocalDate, limit: Int): List<Task> {
        val rows = dao.getActiveParentsPlannedBetween(
            from = today.minusDays(SCHEDULE_PAST_DAYS).toString(),
            to = today.plusDays(SCHEDULE_FUTURE_DAYS).toString(),
        )
        return rows
            .mapNotNull { row ->
                row.plannedFor.toPlannedDateOrNull()?.let { row to ChronoUnit.DAYS.between(today, it) }
            }
            .filter { (_, offset) -> offset != 0L }
            .sortedWith(
                compareBy<Pair<TaskEntity, Long>> { (_, offset) -> abs(offset) }
                    .thenByDescending { (_, offset) -> offset }
                    .thenBy(nullsLast<String>()) { (row, _) -> row.plannedTime }
                    .thenBy { (row, _) -> row.sortOrder },
            )
            .take(limit)
            .map { (row, _) -> row.toSessionTask(plannedFor = row.plannedFor) }
    }

    private suspend fun TaskEntity.toSessionTask(plannedFor: String?): Task = Task(
        id = id,
        title = title,
        description = memo.orEmpty(),
        remindAt = remindAt,
        estimatedMinutes = estimatedMinutes,
        plannedFor = plannedFor,
        plannedTime = plannedTime,
        subtasks = dao.observeSubtasks(id).first()
            .filter { it.status == TaskStatus.ACTIVE.toCode() }
            .sortedBy { it.sortOrder }
            .map { Subtask(id = it.id, title = it.title) },
    )

    override suspend fun applyProposal(sessionId: String, proposal: TaskProposal): ProposalApplication =
        runCatchingCancellable {
            val id = proposal.id
            val before = proposal.before?.withoutCompletedSubtasks()
            val after = proposal.after?.withoutCompletedSubtasks()
            // 확인과 반영이 한 트랜잭션이어야 한다 — 그 사이 대상이 완료·삭제되면 건너뛴 반영이 Applied로 남는다.
            transactions.run {
                // applySplit은 없는 대상을 조용히 건너뛰므로 먼저 가른다.
                if (before != null && getPlacement(before.id) == null) {
                    return@run ProposalApplication(ProposalResult.Failed(id, TARGET_NOT_FOUND))
                }
                when (proposal.change) {
                    ProposalChange.CREATED -> {
                        val task = checkNotNull(after)
                        ProposalApplication(ProposalResult.Applied(id, task.id), applyDump(sessionId, listOf(task)))
                    }
                    ProposalChange.CHANGED -> {
                        val target = checkNotNull(before)
                        // 되돌리기는 이 스탬프로 카드가 지운 하위 작업만 되살린다.
                        val now = utcNowIsoMillis()
                        ProposalApplication(
                            ProposalResult.Applied(id, target.id),
                            changeTo(sessionId, target, checkNotNull(after), now),
                            deletedAt = now,
                        )
                    }
                    ProposalChange.DELETED -> {
                        val target = checkNotNull(before)
                        val now = utcNowIsoMillis()
                        dao.softDeleteWithSubtasks(target.id, deletedAt = now, updatedAt = now)
                        ProposalApplication(ProposalResult.Applied(id, target.id), deletedAt = now)
                    }
                }
            }
        }.getOrElse {
            crashReporter.recordException(it)
            ProposalApplication(ProposalResult.Failed(proposal.id, APPLY_FAILED))
        }

    override suspend fun recordProposalResult(sessionId: String, result: ProposalResult) {
        val wire = result.toRequestDto()
        conversations.upsertProposalResult(
            ChatProposalResultEntity(
                wire.proposalId, sessionId, wire.decision, wire.applyStatus, wire.appliedItemId, wire.applyErrorCode,
            ),
        )
    }

    override suspend fun undoProposal(
        sessionId: String,
        proposal: TaskProposal,
        deletedAt: String?,
        completedIds: List<String>,
    ): Boolean =
        runCatchingCancellable {
            val now = utcNowIsoMillis()
            transactions.run {
                when (proposal.change) {
                    ProposalChange.CREATED ->
                        dao.softDeleteWithSubtasks(checkNotNull(proposal.after).id, deletedAt = now, updatedAt = now)
                    // 그 삭제가 찍은 시각의 행만 되살린다 — 먼저·나중에 따로 지운 행은 지운 채 남는다.
                    ProposalChange.DELETED ->
                        dao.restoreSoftDeleted(checkNotNull(proposal.before).id, checkNotNull(deletedAt), updatedAt = now)
                    // 반영한 값을 기준선으로 원래 값을 다시 반영한다 — 반영 뒤 사용자가 고친 축은 그대로 둔다.
                    ProposalChange.CHANGED -> {
                        val original = checkNotNull(proposal.before).withoutCompletedSubtasks()
                        check(getPlacement(original.id) != null) { "undo target is not active" }
                        deletedAt?.let { dao.restoreSoftDeleted(original.id, it, updatedAt = now) }
                        // 반영은 완료 행을 건너뛰므로 수락이 완료로 돌린 단계를 먼저 연다 — 그 뒤 사용자가 다시 연 단계는 그대로다.
                        completedIds.filter { dao.getTask(it)?.status == TaskStatus.DONE.toCode() }
                            .forEach { dao.setStatus(it, TaskStatus.ACTIVE.toCode(), completedAt = null, updatedAt = now) }
                        val applied = checkNotNull(proposal.after).withoutCompletedSubtasks().asApplied(original)
                        // 원래 값의 소요 시간 없음은 그대로 되돌린다 — 60분 기본값은 사용자가 확정한 카드의 몫이다.
                        changeTo(sessionId, applied, original, now, defaultsEstimate = false)
                    }
                }
            }
            recordProposalResult(sessionId, ProposalResult.Rejected(proposal.id))
        }.onFailure { crashReporter.recordException(it) }.isSuccess

    /** [target]에서 [card]로 바꾼다. 제안을 받은 뒤 사용자가 고친 단계는 카드에서 빠져도 지우지 않는다 — 기준선에서 뺀다. */
    private suspend fun changeTo(
        sessionId: String,
        target: Task,
        card: Task,
        now: String,
        defaultsEstimate: Boolean = true,
    ): List<CreatedTask> {
        val kept = card.subtasks.mapTo(HashSet()) { it.id }
        val untouched = target.copy(
            subtasks = target.subtasks.filter { it.id in kept || dao.getTask(it.id)?.title == it.title },
        )
        return split(sessionId, untouched, card, baselineHasSchedule = true, now = now, defaultsEstimate = defaultsEstimate)
    }

    /**
     * 반영이 실제로 남긴 값 — 날짜가 있고 소요 시간이 없는 카드는 60분으로 저장했고, 카드에서 빠진 [original]의 단계는
     * 지웠거나(스탬프로 되살린다) 사용자가 고쳐 남겼다. 기준선에 원래 값으로 넣어야 고친 단계를 덮지 않는다.
     */
    private fun Task.asApplied(original: Task): Task {
        val ids = subtasks.mapTo(HashSet()) { it.id }
        return copy(
            estimatedMinutes = estimatedMinutes ?: DATED_DEFAULT_ESTIMATE_MINUTES.takeIf { plannedFor != null },
            subtasks = subtasks + original.subtasks.filterNot { it.id in ids },
        )
    }

    override suspend fun applyTurn(
        sessionId: String,
        sent: List<Task>,
        received: List<Task>,
    ): List<CreatedTask> = apply(sessionId, sent, received, emptyList(), isCardSave = false)

    override suspend fun applyDump(sessionId: String, items: List<Task>): List<CreatedTask> =
        apply(sessionId, emptyList(), items, emptyList(), isCardSave = true)

    override suspend fun applySplit(sessionId: String, baseline: Task?, card: Task): List<CreatedTask> =
        split(sessionId, baseline, card, baselineHasSchedule = false)

    // 제안의 기준선은 서버가 일정까지 채워 보낸 값이라 날짜 없음도 "날짜 없던 행"으로 읽는다.
    private suspend fun split(
        sessionId: String,
        baseline: Task?,
        card: Task,
        baselineHasSchedule: Boolean,
        now: String = utcNowIsoMillis(),
        defaultsEstimate: Boolean = true,
    ): List<CreatedTask> {
        val kept = card.subtasks.mapTo(HashSet()) { it.id }
        val removed = baseline?.subtasks.orEmpty().map { it.id }.filterNot { it in kept }
        return apply(
            sessionId, listOfNotNull(baseline), listOf(card), removed, isCardSave = true, baselineHasSchedule, now, defaultsEstimate,
        )
    }

    // 두 시각 모두 턴당 1회 — 항목마다 계산하면 자정을 걸친 반영에서 형제가 다른 날로 갈린다.
    private suspend fun apply(
        sessionId: String,
        sent: List<Task>,
        received: List<Task>,
        removedSubtaskIds: List<String>,
        isCardSave: Boolean,
        baselineHasSchedule: Boolean = false,
        now: String = utcNowIsoMillis(),
        defaultsEstimate: Boolean = true,
    ): List<CreatedTask> = transactions.run {
        val today = logicalTodayKey()
        val createdTasks = mutableListOf<CreatedTask>()
        val sentById = sent.associateBy { it.id }

        /**
         * 하위 단계는 [plan]이 null이다(소요 시간·알림·날짜·시각 축이 없다) — 새 행은 날짜만 오늘로 두고 기존 행의 값은 덮지 않는다.
         *
         * @return 반영했으면 true, 건너뛰었으면 false(하위도 손대지 않는다).
         */
        suspend fun applyNode(
            id: String,
            title: String,
            description: String?,
            sentTitle: String?,
            sentDescription: String?,
            parentId: String?,
            plan: Task?,
            sentPlan: Task?,
        ): Boolean {
            val existing = dao.getTask(id)
            val cardDate = plan?.plannedFor
            val cardTime = plan?.plannedTime.takeIf { cardDate != null }
            val planMinutes = plan?.estimatedMinutes ?: DATED_DEFAULT_ESTIMATE_MINUTES.takeIf { cardDate != null && defaultsEstimate }
            when {
                // 대기 중 사용자가 지운 항목 — 서버는 아직 모른다. 되살리지 않는다.
                existing == null && sentTitle != null -> return false
                existing == null -> {
                    val entity = TaskEntity(
                        id = id,
                        title = title,
                        memo = description?.ifBlank { null },
                        estimatedMinutes = planMinutes,
                        remindAt = plan?.remindAt,
                        // 날짜를 말하지 않은 새 큰 할 일은 투두리스트 항목이다. 하위 단계의 새 행은 오늘이다.
                        plannedFor = cardDate ?: today.takeIf { plan == null },
                        plannedTime = cardTime,
                        status = TaskStatus.ACTIVE.toCode(),
                        parentId = parentId,
                        // 삽입마다 다시 읽어야 같은 트랜잭션의 형제끼리 값이 겹치지 않는다.
                        sortOrder = dao.nextSortOrder(parentId),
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
                    // 두 축은 값 자체가 null일 수 있어 "보냈는가"를 값이 아니라 [sentPlan]의 유무로 가른다.
                    val mergedMinutes = when {
                        plan == null -> existing.estimatedMinutes
                        sentPlan != null && existing.estimatedMinutes != sentPlan.estimatedMinutes ->
                            existing.estimatedMinutes
                        // 자동 반영은 AI가 요청 값을 돌려준 그대로 쓴다 — 60분 기본값은 사용자가 확정한 카드 저장의 몫이다.
                        isCardSave -> planMinutes
                        else -> plan.estimatedMinutes
                    }
                    // 보낸 행의 날짜·시각이 그사이 바뀌었으면 사용자 값이 이긴다. 카드 저장의 날짜 없는 기준선은 일정 필드가
                    // 없던 옛 쪼개기 카드일 수 있어 옮겨졌는지 가릴 근거가 없으므로 카드 값을 쓴다(제안 기준선은 제외).
                    val movedWhileWaiting = sentPlan != null &&
                        (sentPlan.plannedFor != null || !isCardSave || baselineHasSchedule) &&
                        (existing.plannedFor != sentPlan.plannedFor || existing.plannedTime != sentPlan.plannedTime)
                    // 자동 반영의 null은 응답이 기존 날짜를 돌려주지 않은 것이라 지움은 [Task.scheduleCleared]로만 온다.
                    // 카드 저장은 보낸 날짜를 뺐을 때 지운다.
                    val clearsDate = plan != null && cardDate == null &&
                        (plan.scheduleCleared || isCardSave && sentPlan?.plannedFor != null)
                    val writesSchedule = cardDate != null || clearsDate
                    val mergedRemindAt = when {
                        plan == null -> existing.remindAt
                        // 날짜를 지우면 알림도 함께 지운다 — 대기 중 고친 알림이라도 날짜 없는 할 일에 남기지 않는다.
                        clearsDate && !movedWhileWaiting -> null
                        sentPlan != null && existing.remindAt != sentPlan.remindAt -> existing.remindAt
                        // 응답의 알림은 막힌 일정 변경을 따라 옮겨진 값이라 함께 버린다.
                        movedWhileWaiting && writesSchedule -> existing.remindAt
                        else -> plan.remindAt
                    }
                    val mergedRemind =
                        if (isSameInstant(mergedRemindAt, existing.remindAt)) existing.remindAt else mergedRemindAt
                    // 값이 그대로면 쓰지 않는다 — updateSnapshot은 값과 무관하게 updated_at을 올린다.
                    if (mergedTitle != existing.title || mergedMemo != existing.memo ||
                        mergedMinutes != existing.estimatedMinutes || mergedRemind != existing.remindAt
                    ) {
                        dao.updateSnapshot(id, mergedTitle, mergedMemo, mergedMinutes, mergedRemind, now)
                    }
                    if (writesSchedule && !movedWhileWaiting &&
                        (cardDate != existing.plannedFor || cardTime != existing.plannedTime)
                    ) {
                        dao.setPlannedDateTime(id, cardDate, cardTime, now)
                    }
                }
            }
            return true
        }

        received.forEach { task ->
            val sentTask = sentById[task.id]
            val applied = applyNode(
                id = task.id,
                title = task.title,
                description = task.description,
                sentTitle = sentTask?.title,
                sentDescription = sentTask?.description,
                parentId = null,
                plan = task,
                sentPlan = sentTask,
            )
            if (!applied) return@forEach

            val sentSubtasks = sentTask?.subtasks.orEmpty().associateBy { it.id }
            task.subtasks.forEach { subtask ->
                applyNode(
                    id = subtask.id,
                    title = subtask.title,
                    description = null,
                    sentTitle = sentSubtasks[subtask.id]?.title,
                    sentDescription = null,
                    parentId = task.id,
                    plan = null,
                    sentPlan = null,
                )
            }
        }

        if (removedSubtaskIds.isNotEmpty()) dao.softDeleteActiveSubtasks(removedSubtaskIds, now, now)

        createdTasks
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    override fun observeConversation(limit: Int): Flow<SessionHistoryWindow?> {
        val pointer = conversations.observePointer(CHAT_POINTER_KIND)
        // 메시지 쿼리는 대화가 바뀔 때만 다시 구독한다 — turn_seq·server_session_id 갱신은 포인터 쿼리만 다시 돈다.
        return pointer.map { it?.conversationId }.distinctUntilChanged().flatMapLatest { conversationId ->
            if (conversationId == null) {
                flowOf(null)
            } else {
                combine(
                    pointer.filterNotNull().filter { it.conversationId == conversationId },
                    conversations.observeNewest(conversationId, limit),
                ) { current, newestFirst -> current.toWindow(newestFirst) }
            }
        }.distinctUntilChanged()
    }

    override suspend fun startConversation(seed: List<StoredMessage>): String {
        val conversationId = UUID.randomUUID().toString()
        conversations.start(
            pointer = ChatPointerEntity(
                kind = CHAT_POINTER_KIND,
                conversationId = conversationId,
                serverSessionId = null,
                turnSeq = 0,
            ),
            seed = seed.mapIndexed { seq, message ->
                ChatMessageEntity(
                    conversationId = conversationId,
                    seq = seq,
                    messageId = message.messageId,
                    payload = message.payload,
                )
            },
        )
        return conversationId
    }

    override suspend fun appendMessage(conversationId: String, message: StoredMessage) {
        conversations.append(conversationId, message.messageId, message.payload)
    }

    override suspend fun appendMessages(conversationId: String, messages: List<StoredMessage>) {
        conversations.appendMessageGroup(conversationId, messages)
    }

    override suspend fun updateMessage(conversationId: String, messageId: String, payload: String): Boolean =
        conversations.updatePayload(conversationId, messageId, payload) > 0

    override suspend fun closeBundle(conversationId: String, closed: StoredMessage?, rejected: StoredMessage) {
        // 채팅 DB의 @Transaction 메서드 하나다 — 주입된 transactions는 UntangleDatabase용이라 이 DAO를 묶지 못한다.
        if (closed == null) {
            conversations.deleteLast(conversationId, rejected.payload)
        } else {
            conversations.updateAndDeleteLast(conversationId, closed.messageId, closed.payload, rejected.payload)
        }
    }

    override suspend fun setServerSession(conversationId: String, serverSessionId: String?) {
        conversations.setServerSession(conversationId, serverSessionId)
    }

    override suspend fun setTurnSeq(conversationId: String, turnSeq: Int) {
        conversations.setTurnSeq(conversationId, turnSeq)
    }

    override suspend fun markDone(ids: List<String>): List<String> = transactions.run {
        val now = utcNowIsoMillis()
        ids.distinct().filter { id ->
            val task = dao.getTask(id)
            if (task == null || task.status != TaskStatus.ACTIVE.toCode()) {
                false
            } else {
                dao.setStatus(id = id, status = TaskStatus.DONE.toCode(), completedAt = now, updatedAt = now)
                true
            }
        }
    }

    override suspend fun chat(
        sessionId: String,
        message: String,
        tasks: List<Task>,
    ): ChatOutcome<ChatTurn> = turn(sessionId, tasks) { ChatTurnRequest(it, message = message) }

    override suspend fun submitAnswers(
        sessionId: String,
        questionSetId: String,
        answers: List<QuestionAnswer>,
        tasks: List<Task>,
    ): ChatOutcome<ChatTurn> = turn(sessionId, tasks) {
        ChatTurnRequest(it, questionSetId = questionSetId, answers = answers.map { answer -> answer.toRequestDto() })
    }.let { outcome ->
        // 서버의 422는 같은 본문을 다시 보내도 같다 — 24시간 만료도 여기로 와서 닫힌 묶음으로 다룬다.
        val rejected = outcome is ChatOutcome.Failure &&
            outcome.status == HttpResponseStatus.UnprocessableEntity && outcome.oversizedTaskTitle == null
        if (rejected) (outcome as ChatOutcome.Failure).copy(bundleNotPending = true) else outcome
    }

    private suspend fun turn(
        sessionId: String,
        tasks: List<Task>,
        body: (List<TaskRequestDto>) -> ChatTurnRequest,
    ): ChatOutcome<ChatTurn> {
        tasks.firstOrNull { it.subtasks.size > SERVER_SUBTASK_LIMIT }?.let {
            return ChatOutcome.Failure(HttpResponseStatus.UnprocessableEntity, oversizedTaskTitle = it.title)
        }
        // 서버가 할 일을 읽기 전에 기기 변경을 먼저 올린다 — 안 올리면 AI가 지운 할 일을 다룬다. 결과는
        // 헤더로만 알리고 전송을 막지 않는다. 재시도는 같은 결과를 다시 싣는다.
        val flush = taskFlusher.flushPending(TASK_FLUSH_BUDGET).wire
        val pending = conversations.proposalResults(sessionId)
        val request = body(tasks.map { it.toRequestDto() }).copy(
            proposalResults = pending.map {
                ProposalResultRequestDto(it.proposalId, it.decision, it.applyStatus, it.appliedItemId, it.applyErrorCode)
            },
        )
        val outcome = callAi { key -> remote.chat(sessionId, request, key, flush).toChatTurn() }.markResponse()
        // 보낸 것만 지운다 — 대기 중에 결정한 카드는 다음 요청에 실린다.
        if (outcome is ChatOutcome.Success) conversations.deleteSentProposalResults(sessionId, pending)
        return outcome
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
            return ChatOutcome.Failure(
                e.toFailureStatus(),
                quotaExceeded = e.isQuotaExceeded(),
                bundleNotPending = e.isBundleNotPending(),
            )
        }
    }

    private fun isRetriable(e: Throwable): Boolean = when (e) {
        is HttpResponseException -> e.status == HttpResponseStatus.ServiceUnavailable
        is java.net.SocketTimeoutException -> true
        else -> false
    }

    /** 파싱 실패·본문 없음은 false — 할당량 소진이라 단정할 근거가 없으면 "잠시 몰림"으로 다룬다. */
    private fun Throwable.isQuotaExceeded(): Boolean =
        problemOf(HttpResponseStatus.TooManyRequests)?.title?.trim().equals("Quota exceeded", ignoreCase = true)

    private fun Throwable.isBundleNotPending(): Boolean =
        problemOf(HttpResponseStatus.Conflict)?.code == "question_set_not_pending"

    private fun Throwable.problemOf(status: HttpResponseStatus): ProblemDto? {
        if (this !is HttpResponseException || this.status != status) return null
        val body = cause?.message ?: return null
        return runCatching { PROBLEM_JSON.decodeFromString(ProblemDto.serializer(), body) }.getOrNull()
    }

    private fun Throwable.toFailureStatus(): HttpResponseStatus? = when (this) {
        is HttpResponseException -> status
        else -> null
    }

    private companion object {
        // feature:plan `blockMinutes`의 기본값(DEFAULT_BLOCK_MINUTES)과 같은 값이다 — 한쪽을 바꾸면 다른 쪽도 맞춘다.
        const val DATED_DEFAULT_ESTIMATE_MINUTES = 60

        // 서버가 받는 요청 목록 상한이다 — 넘기면 요청 전체가 거절된다.
        const val SERVER_TASK_LIMIT = 20

        // 서버가 받는 할 일 하나의 하위 단계 상한이다 — 하나라도 넘기면 요청 전체가 422다. `chat_error_too_many_subtasks`의 숫자와 같다.
        const val SERVER_SUBTASK_LIMIT = 15

        // 일정은 목록 합계가 15건이 될 때까지만 채워 새 후보 5건 이상의 자리를 남긴다("목록 + 새 후보 ≤ 20").
        const val SCHEDULE_FILL_LIMIT = 15

        const val SCHEDULE_PAST_DAYS = 7L
        const val SCHEDULE_FUTURE_DAYS = 14L

        const val MAX_RETRIES = 2

        const val RETRY_DELAY_MILLIS = 600L

        // 넘기면 기다리지 않고 보낸다 — 대기는 타이핑 표시 안에 들어가고, 올리기는 뒤에서 이어진다.
        val TASK_FLUSH_BUDGET = 2.seconds
    }
}

/** 에러 본문 파싱은 피처 소유 — core:network의 `Json`은 성공 응답 계약이라 여기서 건드리지 않는다. */
private val PROBLEM_JSON = Json { ignoreUnknownKeys = true }

private const val TARGET_NOT_FOUND = "target_not_found"
private const val APPLY_FAILED = "apply_failed"

// 요청 목록이 활성 하위 작업만 싣는다 — 완료된 것을 카드에 남기면 적용이 완료 상태를 건드린다.
private fun Task.withoutCompletedSubtasks(): Task = copy(subtasks = subtasks.filterNot { it.isCompleted })

// 서버가 알림 시각을 `...Z`·`+09:00` 등 다른 표기로 다시 직렬화하므로 문자열이 아니라 시각으로 비교한다.
private fun isSameInstant(a: String?, b: String?): Boolean {
    if (a == null || b == null) return a == b
    val x = runCatching { OffsetDateTime.parse(a).toInstant() }.getOrNull()
    val y = runCatching { OffsetDateTime.parse(b).toInstant() }.getOrNull()
    return if (x != null && y != null) x == y else a == b
}

// 기기에 저장된 대화 포인터가 이 kind 값으로 찾아진다 — 바꾸면 기존 대화를 잃는다.
private const val CHAT_POINTER_KIND = 1
private const val TITLE_QUERY_CHUNK = 900

private fun ChatPointerEntity.toWindow(newestFirst: List<ChatMessageEntity>) = SessionHistoryWindow(
    conversationId = conversationId,
    serverSessionId = serverSessionId,
    turnSeq = turnSeq,
    messages = newestFirst.reversed().map { StoredRow(it.seq, StoredMessage(it.messageId, it.payload)) },
)
