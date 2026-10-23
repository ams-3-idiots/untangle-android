package com.untangle.feature.chat.data.repository

import com.untangle.core.analytics.crash.api.CrashReporter
import com.untangle.core.common.result.runCatchingCancellable
import com.untangle.core.common.time.logicalTodayKey
import com.untangle.core.common.time.toUtcIsoMillis
import com.untangle.core.common.time.utcNowIsoMillis
import com.untangle.core.database.TransactionRunner
import com.untangle.core.database.dao.TaskDao
import com.untangle.core.database.model.TaskEntity
import com.untangle.core.network.checkResponse
import com.untangle.core.network.error.HttpResponseException
import com.untangle.core.network.error.HttpResponseStatus
import com.untangle.feature.chat.data.local.TangleSyncStore
import com.untangle.feature.chat.data.mapper.toCode
import com.untangle.feature.chat.data.remote.dto.ProblemDto
import com.untangle.feature.chat.data.remote.dto.TangleAnswerDto
import com.untangle.feature.chat.data.remote.dto.TangleChatRequestDto
import com.untangle.feature.chat.data.remote.dto.TangleChatResponseDto
import com.untangle.feature.chat.data.remote.dto.TangleContextDto
import com.untangle.feature.chat.data.remote.dto.TangleErrorEnvelopeDto
import com.untangle.feature.chat.data.remote.dto.TangleInputDto
import com.untangle.feature.chat.data.remote.dto.TangleProposalResultDto
import com.untangle.feature.chat.data.remote.dto.TangleSyncItemDto
import com.untangle.feature.chat.data.remote.dto.TangleSyncRequestDto
import com.untangle.feature.chat.data.remote.dto.TangleSyncSubtaskDto
import com.untangle.feature.chat.data.remote.dto.TangleTargetDto
import com.untangle.feature.chat.data.remote.service.TangleService
import com.untangle.feature.chat.domain.model.ChatOutcome
import com.untangle.feature.chat.domain.model.TANGLE_PLAN
import com.untangle.feature.chat.domain.model.TANGLE_TODO
import com.untangle.feature.chat.domain.model.TangleApplyResult
import com.untangle.feature.chat.domain.model.TangleFieldChange
import com.untangle.feature.chat.domain.model.TangleInput
import com.untangle.feature.chat.domain.model.TangleItem
import com.untangle.feature.chat.domain.model.TangleOperation
import com.untangle.feature.chat.domain.model.TangleProgress
import com.untangle.feature.chat.domain.model.TangleProposal
import com.untangle.feature.chat.domain.model.TangleSubtaskSpec
import com.untangle.feature.chat.domain.model.TangleTarget
import com.untangle.feature.chat.domain.model.TangleTurn
import com.untangle.feature.chat.domain.model.TaskStatus
import com.untangle.feature.chat.domain.model.toPlannedDateOrNull
import com.untangle.feature.chat.domain.model.toPlannedTimeOrNull
import com.untangle.feature.chat.domain.repository.TangleRepository
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.intOrNull
import java.io.IOException
import java.net.SocketTimeoutException
import java.time.Duration
import java.time.OffsetDateTime
import java.time.ZoneId
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
internal class TangleRepositoryImpl @Inject constructor(
    private val dao: TaskDao,
    private val service: TangleService,
    private val store: TangleSyncStore,
    private val transactions: TransactionRunner,
    private val crashReporter: CrashReporter,
) : TangleRepository {

    /** 채팅 전 동기화와 수락·거절 뒤 동기화가 겹쳐 같은 기준 시각을 두 번 쓰지 않게 한 번에 하나만 보낸다. */
    private val syncMutex = Mutex()

    override suspend fun selectedTargets(ids: List<String>): List<TangleTarget> =
        ids.distinct().mapNotNull { id ->
            dao.getTask(id)
                ?.takeIf { it.parentId == null && !it.isSample && it.status != TaskStatus.ARCHIVED.toCode() }
                ?.let { TangleTarget(category = it.category(), id = it.id) }
        }.take(MAX_SELECTED_TARGETS)

    override suspend fun chat(
        sessionId: String,
        turnId: String,
        input: TangleInput,
        targets: List<TangleTarget>,
    ): ChatOutcome<TangleTurn> {
        // 탱글은 앱 항목을 동기화로만 안다 — 바뀐 항목을 먼저 올려야 검색·멘션 대상이 보인다.
        sync()
        val body = TangleChatRequestDto(
            sessionId = sessionId,
            turnId = turnId,
            input = when (input) {
                is TangleInput.Text -> TangleInputDto(text = input.text)
                is TangleInput.Answers -> TangleInputDto(
                    answers = input.answers.map { (questionId, answer) ->
                        TangleAnswerDto(questionId = questionId, optionId = answer.optionId, text = answer.text)
                    },
                )
            },
            context = TangleContextDto(
                requestedAt = OffsetDateTime.now().format(REQUESTED_AT_FORMAT),
                timeZone = ZoneId.systemDefault().id,
                selectedTargets = targets.map { TangleTargetDto(category = it.category, id = it.id) },
            ),
        )
        var attempt = 0
        while (true) {
            val result = runCatchingCancellable { checkResponse(service.chat(body)) }
            val response = result.getOrNull()
            if (response != null) {
                return response.toTurn()?.let { ChatOutcome.Success(it) } ?: run {
                    crashReporter.log("tangle chat without response_id")
                    ChatOutcome.Failure(status = null, tangleErrorCode = MISSING_RESPONSE)
                }
            }
            val error = result.exceptionOrNull()!!
            // 같은 turn_id·같은 본문의 재전송은 탱글이 저장된 응답을 돌려준다(처리 중이면 409).
            if (error.isRetriable() && attempt < MAX_RETRIES) {
                attempt++
                delay(RETRY_DELAY_MILLIS * attempt)
                continue
            }
            if (error !is IOException && error !is HttpResponseException) {
                crashReporter.log("tangle chat residual failure")
                crashReporter.recordException(error)
            }
            return error.toFailure()
        }
    }

    override suspend fun progress(sessionId: String, turnId: String): TangleProgress? =
        runCatchingCancellable { checkResponse(service.progress(sessionId, turnId)) }
            .getOrNull()
            ?.let { TangleProgress(stage = it.stage, label = it.label?.takeIf(String::isNotBlank), step = it.step) }

    override suspend fun accept(sessionId: String?, proposal: TangleProposal): TangleApplyResult {
        val result = runCatchingCancellable { transactions.run { applyProposal(sessionId, proposal) } }
            .getOrElse { error ->
                val code = (error as? ApplyFailure)?.code ?: run {
                    crashReporter.log("tangle apply residual failure")
                    crashReporter.recordException(error)
                    ERROR_APPLY_FAILED
                }
                TangleApplyResult.Failed(code)
            }
        store.addPendingResult(
            when (result) {
                is TangleApplyResult.Applied -> TangleProposalResultDto(
                    proposalId = proposal.proposalId,
                    decision = DECISION_ACCEPTED,
                    applyStatus = APPLY_APPLIED,
                    appliedItemId = result.itemId,
                    applyErrorCode = null,
                )
                is TangleApplyResult.Failed -> TangleProposalResultDto(
                    proposalId = proposal.proposalId,
                    decision = DECISION_ACCEPTED,
                    applyStatus = APPLY_FAILED,
                    appliedItemId = null,
                    applyErrorCode = result.code,
                )
            },
        )
        return result
    }

    override suspend fun reject(proposalId: String) {
        store.addPendingResult(
            TangleProposalResultDto(
                proposalId = proposalId,
                decision = DECISION_REJECTED,
                applyStatus = null,
                appliedItemId = null,
                applyErrorCode = null,
            ),
        )
    }

    override suspend fun sync(): Boolean = syncMutex.withLock {
        // 조회 직전 시각을 다음 기준으로 쓴다 — 보내는 동안 바뀐 행은 이보다 뒤라 다음 동기화에 다시 실린다.
        val startedAt = utcNowIsoMillis()
        val parents = runCatchingCancellable { dao.getParentsChangedSince(store.watermark) }.getOrElse { return@withLock false }
        val pending = store.pendingResults()
        if (parents.isEmpty() && pending.isEmpty()) return@withLock true
        val itemChunks = parents.chunked(MAX_SYNC_BATCH).ifEmpty { listOf(emptyList()) }
        val resultChunks = pending.chunked(MAX_SYNC_BATCH)
        val chunkCount = maxOf(itemChunks.size, resultChunks.size)
        for (index in 0 until chunkCount) {
            val items = itemChunks.getOrNull(index).orEmpty().map { it.toSyncItem() }
            val results = resultChunks.getOrNull(index).orEmpty()
            val sent = runCatchingCancellable {
                checkResponse(service.sync(TangleSyncRequestDto(items = items, proposalResults = results)))
            }
            if (sent.isFailure) return@withLock false
            // `unavailable`(없거나 남의 제안)도 서버가 확인한 것이라 다시 보내지 않는다.
            store.removePendingResults(results.mapTo(HashSet()) { it.proposalId })
        }
        if (parents.isNotEmpty()) store.watermark = startedAt
        true
    }

    /* ===== 제안 적용 ===== */

    private suspend fun applyProposal(sessionId: String?, proposal: TangleProposal): TangleApplyResult {
        val operations = proposal.content?.operations.orEmpty()
        if (operations.isEmpty()) throw ApplyFailure(ERROR_UNSUPPORTED)
        val now = utcNowIsoMillis()
        val today = logicalTodayKey()
        val first = operations.first()
        if (first.op == OP_CREATE) {
            if (operations.size != 1) throw ApplyFailure(ERROR_UNSUPPORTED)
            val item = first.item ?: throw ApplyFailure(ERROR_INVALID)
            return TangleApplyResult.Applied(itemId = create(item, sessionId, now, today), deleted = false)
        }
        val targetId = proposal.targetItemId ?: throw ApplyFailure(ERROR_TARGET_NOT_FOUND)
        val target = dao.getTask(targetId)
            ?.takeIf { it.parentId == null && it.status != TaskStatus.ARCHIVED.toCode() }
            ?: throw ApplyFailure(ERROR_TARGET_NOT_FOUND)
        if (first.op == OP_DELETE) {
            if (operations.size != 1) throw ApplyFailure(ERROR_UNSUPPORTED)
            dao.softDeleteWithSubtasks(target.id, now, now)
            return TangleApplyResult.Applied(itemId = target.id, deleted = true)
        }
        operations.forEach { operation ->
            when (operation.op) {
                OP_MOVE -> move(target.id, operation, now)
                OP_UPDATE -> update(target.id, operation.changes.orEmpty(), now)
                OP_SET_SUBTASKS -> setSubtasks(target.id, operation.subtasks.orEmpty(), now, today)
                else -> throw ApplyFailure(ERROR_UNSUPPORTED)
            }
        }
        return TangleApplyResult.Applied(itemId = target.id, deleted = false)
    }

    private suspend fun create(item: TangleItem, sessionId: String?, now: String, today: String): String {
        val title = item.title?.trim()?.takeIf(String::isNotEmpty) ?: throw ApplyFailure(ERROR_INVALID)
        val date = if (item.isPlan) {
            item.date?.takeIf { it.toPlannedDateOrNull() != null } ?: throw ApplyFailure(ERROR_INVALID)
        } else {
            null
        }
        val time = item.time?.takeIf { date != null && it.toPlannedTimeOrNull() != null }
        val id = UUID.randomUUID().toString()
        val parent = TaskEntity(
            id = id,
            title = title,
            memo = item.memo?.trim()?.ifEmpty { null },
            estimatedMinutes = item.estimatedMinutes?.takeIf { it > 0 }
                ?: DATED_DEFAULT_ESTIMATE_MINUTES.takeIf { date != null },
            remindAt = remindAt(date, time, item.reminderMinutesBefore),
            plannedFor = date,
            plannedTime = time,
            status = TaskStatus.ACTIVE.toCode(),
            sortOrder = dao.nextSortOrder(null),
            sourceSessionId = sessionId,
            createdAt = now,
            updatedAt = now,
        )
        if (dao.insertIfAbsent(parent) == -1L) throw ApplyFailure(ERROR_APPLY_FAILED)
        item.subtasks.orEmpty().forEach { subtask ->
            val subtaskTitle = subtask.title?.trim()?.takeIf(String::isNotEmpty) ?: return@forEach
            insertSubtask(id, subtaskTitle, dao.nextSortOrder(id), now, today)
        }
        return id
    }

    private suspend fun move(id: String, operation: TangleOperation, now: String) {
        when (operation.category) {
            TANGLE_PLAN -> {
                val date = operation.date?.takeIf { it.toPlannedDateOrNull() != null } ?: throw ApplyFailure(ERROR_INVALID)
                val time = operation.time?.takeIf { it.toPlannedTimeOrNull() != null }
                dao.setPlannedDateTime(id, date, time, now)
                dao.setRemindAt(id, remindAt(date, time, operation.reminderMinutesBefore), now)
                val current = dao.getTask(id) ?: throw ApplyFailure(ERROR_TARGET_NOT_FOUND)
                // 계획 타임라인 블록은 소요 시간이 있어야 그려진다 — 비어 있으면 앱의 기본값을 둔다.
                if (current.estimatedMinutes == null) {
                    dao.updateSnapshot(id, current.title, current.memo, DATED_DEFAULT_ESTIMATE_MINUTES, current.remindAt, now)
                }
            }
            TANGLE_TODO -> {
                dao.setPlannedDateTime(id, null, null, now)
                dao.setRemindAt(id, null, now)
            }
            else -> throw ApplyFailure(ERROR_UNSUPPORTED)
        }
    }

    private suspend fun update(id: String, changes: List<TangleFieldChange>, now: String) {
        val current = dao.getTask(id) ?: throw ApplyFailure(ERROR_TARGET_NOT_FOUND)
        var title = current.title
        var memo = current.memo
        var estimated = current.estimatedMinutes
        var date = current.plannedFor
        var time = current.plannedTime
        var reminder = reminderMinutesBefore(current.plannedFor, current.plannedTime, current.remindAt)
        var scheduleChanged = false
        changes.forEach { change ->
            val value = change.value?.takeUnless { it is JsonNull } as? JsonPrimitive
            when (change.field) {
                FIELD_TITLE -> title = value?.content?.trim()?.takeIf(String::isNotEmpty) ?: throw ApplyFailure(ERROR_INVALID)
                FIELD_MEMO -> memo = value?.content?.trim()?.ifEmpty { null }
                FIELD_ESTIMATED -> estimated = value?.let { it.intOrNull?.takeIf { minutes -> minutes > 0 } ?: throw ApplyFailure(ERROR_INVALID) }
                FIELD_DATE -> {
                    if (current.plannedFor == null) throw ApplyFailure(ERROR_UNSUPPORTED)
                    date = value?.content?.takeIf { it.toPlannedDateOrNull() != null } ?: throw ApplyFailure(ERROR_INVALID)
                    scheduleChanged = true
                }
                FIELD_TIME -> {
                    if (current.plannedFor == null) throw ApplyFailure(ERROR_UNSUPPORTED)
                    time = value?.let { it.content.takeIf { text -> text.toPlannedTimeOrNull() != null } ?: throw ApplyFailure(ERROR_INVALID) }
                    scheduleChanged = true
                }
                FIELD_REMINDER -> {
                    if (current.plannedFor == null) throw ApplyFailure(ERROR_UNSUPPORTED)
                    reminder = value?.let { it.intOrNull?.takeIf { minutes -> minutes >= 0 } ?: throw ApplyFailure(ERROR_INVALID) }
                    scheduleChanged = true
                }
                else -> throw ApplyFailure(ERROR_UNSUPPORTED)
            }
        }
        // 날짜·시각이 바뀌면 같은 알림 간격으로 다시 잡는다. 할 일의 알림은 일정과 무관한 축이라 그대로 둔다.
        val remind = if (scheduleChanged) remindAt(date, time, reminder) else current.remindAt
        if (title != current.title || memo != current.memo || estimated != current.estimatedMinutes || remind != current.remindAt) {
            dao.updateSnapshot(id, title, memo, estimated, remind, now)
        }
        if (date != current.plannedFor || time != current.plannedTime) dao.setPlannedDateTime(id, date, time, now)
    }

    /** 최종 목록으로 바꾼다 — 기존 ID는 완료 상태를 지키고 제목·순서만, 빠진 기존 하위는 지우고, ID가 없으면 새로 만든다. */
    private suspend fun setSubtasks(parentId: String, specs: List<TangleSubtaskSpec>, now: String, today: String) {
        val existing = dao.observeSubtasks(parentId).first().associateBy { it.id }
        val keptIds = specs.mapNotNull { it.subtaskId }
        if (keptIds.size != keptIds.toSet().size || keptIds.any { it !in existing }) throw ApplyFailure(ERROR_INVALID)
        existing.keys.filterNot { it in keptIds }.forEach { dao.softDeleteWithSubtasks(it, now, now) }
        // 순서는 지금 최댓값 뒤로 차례대로 다시 잡는다 — 지운 행의 슬롯을 재발급하지 않는 nextSortOrder 규칙과 같다.
        val base = dao.nextSortOrder(parentId)
        specs.forEachIndexed { index, spec ->
            val title = spec.title?.trim()?.takeIf(String::isNotEmpty) ?: throw ApplyFailure(ERROR_INVALID)
            val sortOrder = base + index * SORT_GAP
            val row = spec.subtaskId?.let(existing::get)
            if (row == null) {
                insertSubtask(parentId, title, sortOrder, now, today)
            } else {
                if (row.title != title) dao.updateSnapshot(row.id, title, row.memo, row.estimatedMinutes, row.remindAt, now)
                dao.setSortOrder(row.id, sortOrder, now)
            }
        }
    }

    // 하위 작업의 새 행은 날짜를 오늘로 둔다 — 기존 카드 저장(ChatRepositoryImpl.apply)과 같은 규칙이다.
    private suspend fun insertSubtask(parentId: String, title: String, sortOrder: Long, now: String, today: String) {
        dao.insertIfAbsent(
            TaskEntity(
                id = UUID.randomUUID().toString(),
                title = title,
                plannedFor = today,
                status = TaskStatus.ACTIVE.toCode(),
                parentId = parentId,
                sortOrder = sortOrder,
                createdAt = now,
                updatedAt = now,
            ),
        )
    }

    /* ===== 동기화 항목 ===== */

    private suspend fun TaskEntity.toSyncItem(): TangleSyncItemDto {
        val plan = plannedFor.toPlannedDateOrNull() != null
        val time = plannedTime?.takeIf { plan && it.toPlannedTimeOrNull() != null }
        val subtasks = if (deletedAt == null) dao.observeSubtasks(id).first() else emptyList()
        return TangleSyncItemDto(
            id = id,
            category = if (plan) TANGLE_PLAN else TANGLE_TODO,
            title = title.trim().ifEmpty { UNTITLED },
            isCompleted = status == TaskStatus.DONE.toCode(),
            estimatedMinutes = estimatedMinutes?.takeIf { it > 0 },
            memo = memo?.trim()?.ifEmpty { null },
            position = (sortOrder / SORT_GAP).coerceIn(0L, Int.MAX_VALUE.toLong()).toInt(),
            date = plannedFor.takeIf { plan },
            time = time,
            reminderMinutesBefore = if (plan) reminderMinutesBefore(plannedFor, time, remindAt) else null,
            focusedSeconds = focusedSeconds.coerceAtLeast(0),
            // 보관한 항목은 앱 어디에도 보이지 않으므로 탱글 사본에서도 뺀다.
            deletedAt = deletedAt ?: updatedAt.takeIf { status == TaskStatus.ARCHIVED.toCode() },
            subtasks = subtasks.map {
                TangleSyncSubtaskDto(
                    id = it.id,
                    title = it.title.trim().ifEmpty { UNTITLED },
                    isCompleted = it.status == TaskStatus.DONE.toCode(),
                )
            },
        )
    }

    private fun TaskEntity.category(): String =
        if (plannedFor.toPlannedDateOrNull() != null) TANGLE_PLAN else TANGLE_TODO

    /* ===== 응답·오류 ===== */

    private fun TangleChatResponseDto.toTurn(): TangleTurn? {
        val id = responseId ?: return null
        val ask = ask
        return TangleTurn(
            responseId = id,
            answerText = answer?.text?.takeIf(String::isNotBlank),
            askText = ask?.text?.takeIf(String::isNotBlank),
            questions = ask?.questions.orEmpty().filter { !it.options.isNullOrEmpty() || !it.text.isNullOrBlank() },
            proposals = ask?.proposals.orEmpty(),
            briefing = informationCards.orEmpty().firstOrNull { it.type == BRIEFING_TYPE },
        )
    }

    private fun Throwable.isRetriable(): Boolean = when (this) {
        is HttpResponseException -> status == HttpResponseStatus.ServiceUnavailable || status == HttpResponseStatus.Conflict
        is SocketTimeoutException -> true
        else -> false
    }

    private fun Throwable.toFailure(): ChatOutcome.Failure {
        if (this !is HttpResponseException) return ChatOutcome.Failure(status = null)
        val body = cause?.message
        val tangleCode = body?.let { runCatching { ERROR_JSON.decodeFromString(TangleErrorEnvelopeDto.serializer(), it).error?.code }.getOrNull() }
        val problemTitle = if (tangleCode == null) {
            body?.let { runCatching { ERROR_JSON.decodeFromString(ProblemDto.serializer(), it).title }.getOrNull() }
        } else {
            null
        }
        return ChatOutcome.Failure(
            status = status,
            quotaExceeded = status == HttpResponseStatus.TooManyRequests &&
                problemTitle?.trim().equals("Quota exceeded", ignoreCase = true),
            tangleErrorCode = tangleCode,
            // 백엔드의 403(ProblemDetail)은 다른 사용자의 세션뿐이다. 탱글의 403은 본문 문제라 세션과 무관하다.
            sessionRejected = status == HttpResponseStatus.Forbidden && tangleCode == null,
        )
    }

    private class ApplyFailure(val code: String) : Exception(code)

    private companion object {
        const val MAX_SELECTED_TARGETS = 20
        const val MAX_SYNC_BATCH = 100
        const val MAX_RETRIES = 2
        const val RETRY_DELAY_MILLIS = 1_500L

        // feature:plan `blockMinutes`의 기본값과 같다(ChatRepositoryImpl.DATED_DEFAULT_ESTIMATE_MINUTES).
        const val DATED_DEFAULT_ESTIMATE_MINUTES = 60
        const val SORT_GAP = 1024L

        const val UNTITLED = "제목 없음"
        const val BRIEFING_TYPE = "today_briefing"
        const val MISSING_RESPONSE = "missing_response_id"

        const val OP_CREATE = "create"
        const val OP_MOVE = "move"
        const val OP_UPDATE = "update"
        const val OP_SET_SUBTASKS = "set_subtasks"
        const val OP_DELETE = "delete"

        const val FIELD_TITLE = "title"
        const val FIELD_MEMO = "memo"
        const val FIELD_ESTIMATED = "estimated_minutes"
        const val FIELD_DATE = "date"
        const val FIELD_TIME = "time"
        const val FIELD_REMINDER = "reminder_minutes_before"

        const val DECISION_ACCEPTED = "accepted"
        const val DECISION_REJECTED = "rejected"
        const val APPLY_APPLIED = "applied"
        const val APPLY_FAILED = "failed"

        const val ERROR_TARGET_NOT_FOUND = "target_not_found"
        const val ERROR_UNSUPPORTED = "unsupported_operation"
        const val ERROR_INVALID = "invalid_operation"
        const val ERROR_APPLY_FAILED = "apply_failed"
    }
}

// `OffsetDateTime.toString()`은 초가 0이면 초를 빼고 적는다 — 초까지 늘 적어 서버의 시각 파싱이 표기에 흔들리지 않게 한다.
private val REQUESTED_AT_FORMAT: DateTimeFormatter = DateTimeFormatter.ofPattern("yyyy-MM-dd'T'HH:mm:ssXXX")

/** 에러 본문 파싱은 피처 소유 — core:network의 `Json`은 성공 응답 계약이라 여기서 건드리지 않는다. */
private val ERROR_JSON = Json { ignoreUnknownKeys = true }

/** 기기 시간대의 날짜·시각에서 [minutesBefore]분 앞선 알림 시각. 셋 중 하나라도 없으면 알림이 없다. */
private fun remindAt(date: String?, time: String?, minutesBefore: Int?): String? {
    val day = date.toPlannedDateOrNull() ?: return null
    val start = time.toPlannedTimeOrNull() ?: return null
    if (minutesBefore == null || minutesBefore < 0) return null
    return ZonedDateTime.of(day, start, ZoneId.systemDefault()).minusMinutes(minutesBefore.toLong()).toInstant().toUtcIsoMillis()
}

/** [remindAt]의 역 — 시작 시각보다 늦은 알림은 간격으로 나타낼 수 없어 null이다. */
private fun reminderMinutesBefore(date: String?, time: String?, remindAt: String?): Int? {
    val day = date.toPlannedDateOrNull() ?: return null
    val start = time.toPlannedTimeOrNull() ?: return null
    val remind = remindAt?.let { runCatching { OffsetDateTime.parse(it).toInstant() }.getOrNull() } ?: return null
    val minutes = Duration.between(remind, ZonedDateTime.of(day, start, ZoneId.systemDefault()).toInstant()).toMinutes()
    return minutes.takeIf { it in 0..Int.MAX_VALUE.toLong() }?.toInt()
}
