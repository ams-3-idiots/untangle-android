package com.untangle.feature.notification

import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.ProcessLifecycleOwner
import com.untangle.core.analytics.crash.api.CrashReporter
import com.untangle.core.auth.TokenManager
import com.untangle.core.common.coroutines.ApplicationScope
import com.untangle.core.common.result.runCatchingCancellable
import com.untangle.core.common.time.utcNowIsoMillis
import com.untangle.core.database.dao.EngagementDao
import com.untangle.core.database.dao.TaskDao
import com.untangle.core.database.model.EngagementEventEntity
import com.untangle.core.database.retryOnError
import com.untangle.core.datastore.sync.SyncStatusPreferencesDataSource
import com.untangle.core.network.error.HttpResponseException
import com.untangle.feature.notification.data.local.NotificationDataStore
import com.untangle.feature.notification.data.remote.datasource.EngagementEventRemoteDataSource
import com.untangle.feature.notification.data.remote.datasource.PROBLEM_INSTALLATION_NOT_FOUND
import com.untangle.feature.notification.data.remote.datasource.TooManyRequestsException
import com.untangle.feature.notification.data.remote.datasource.errorCode
import com.untangle.feature.notification.data.remote.dto.EngagementBatchRequestDto
import com.untangle.feature.notification.data.remote.dto.EngagementEventDto
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.merge
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.add
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import java.io.IOException
import java.util.UUID
import java.util.concurrent.atomic.AtomicBoolean
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.random.Random
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds

private const val ACTIVITY_EDITING = "editing"
private const val ACTIVITY_FOCUSING = "focusing"
private const val TYPE_TODAY_TASKS_VIEWED = "today_tasks_viewed"
private const val TYPE_ENGAGEMENT_STATE = "engagement_state_observed"
private const val TYPE_REMINDER_STATE = "reminder_state_observed"
private const val MAX_BATCH = 100
private const val MAX_QUEUE = 1000
private val VIEWED_BATCH_WINDOW = 5.seconds
private val STATE_INTERVAL = 5.minutes
private val FIRST_BACKOFF = 30.seconds
private val MAX_BACKOFF = 15.minutes

@Singleton
class EngagementReporter @Inject internal constructor(
    private val engagementDao: EngagementDao,
    private val taskDao: TaskDao,
    private val syncStatus: SyncStatusPreferencesDataSource,
    private val taskReminders: TaskReminders,
    private val pushRegistration: PushRegistration,
    private val tokenManager: TokenManager,
    private val store: NotificationDataStore,
    private val remote: EngagementEventRemoteDataSource,
    @ApplicationScope private val scope: CoroutineScope,
    private val crashReporter: CrashReporter,
) {

    private val started = AtomicBoolean(false)
    private val foreground = MutableStateFlow(false)
    // 진입·이탈을 순서대로 남긴다 — StateFlow는 빠른 이탈·재진입 한 쌍을 접는다.
    private val lifecycleEvents = Channel<Pair<Boolean, String>>(Channel.UNLIMITED)

    fun start() {
        if (!started.compareAndSet(false, true)) return
        // Activity 기준이라 위젯 조작은 진입·이탈을 만들지 않는다.
        ProcessLifecycleOwner.get().lifecycle.addObserver(
            object : DefaultLifecycleObserver {
                override fun onStart(owner: LifecycleOwner) = onForegroundChanged(true)
                override fun onStop(owner: LifecycleOwner) = onForegroundChanged(false)
            },
        )
        scope.launch {
            runCatchingCancellable { engagementDao.resetForProcessStart() }.onFailure(crashReporter::recordException)
            launch { resetQueueOnAccountChange() }
            launch { recordSessions() }
            launch { recordEngagementState() }
            launch { recordReminderState() }
            sendWhenRequested()
        }
    }

    private fun onForegroundChanged(value: Boolean) {
        foreground.value = value
        lifecycleEvents.trySend(value to utcNowIsoMillis())
    }

    private suspend fun recordSessions() {
        for ((isForeground, occurredAt) in lifecycleEvents) {
            runCatchingCancellable {
                if (isForeground) {
                    engagementDao.startSession(newId(), newId(), occurredAt)
                } else {
                    engagementDao.endSession(newId(), occurredAt)
                }
            }.onFailure(crashReporter::recordException)
        }
    }

    private suspend fun resetQueueOnAccountChange() {
        var previous: String? = null
        tokenManager.userId.filterNotNull().collect { userId ->
            if (previous != null && previous != userId) {
                runCatchingCancellable {
                    engagementDao.resetQueue()
                    if (foreground.value) engagementDao.startSession(newId(), newId(), utcNowIsoMillis())
                }.onFailure(crashReporter::recordException)
            }
            previous = userId
        }
    }

    // 설치가 없으면 보낼 수 없는데 상태 관측은 5분마다 쌓이므로, 설치가 생긴 순간 지금 상태부터 남긴다.
    private val installed get() = store.observeHasId().retryOnError(crashReporter::recordException)

    private suspend fun recordEngagementState(): Nothing = coroutineScope {
        val state = combine(
            foreground,
            engagementDao.observeActivity(ACTIVITY_EDITING).retryOnError(crashReporter::recordException),
            engagementDao.observeActivity(ACTIVITY_FOCUSING).retryOnError(crashReporter::recordException),
            taskDao.observeHasPendingSync().retryOnError(crashReporter::recordException),
            syncStatus.lastSyncSuccessAt,
        ) { isForeground, editing, focusing, pending, syncedAt ->
            buildJsonObject {
                put("foreground", isForeground)
                put("editing", isForeground && editing)
                put("focusing", focusing)
                put("pendingTaskChanges", pending)
                put("syncSucceededAt", syncedAt)
            }.toString()
        }.combine(installed) { properties, isInstalled -> properties.takeIf { isInstalled } }
            .stateIn(this, SharingStarted.Eagerly, null)
        launch { state.filterNotNull().collect { record(TYPE_ENGAGEMENT_STATE, it) } }
        foreground.collectLatest { isForeground ->
            while (isForeground) {
                delay(STATE_INTERVAL)
                state.value?.let { record(TYPE_ENGAGEMENT_STATE, it) }
            }
        }
    }

    private suspend fun recordReminderState() {
        combine(taskReminders.reminderState, installed) { reminders, isInstalled -> reminders.takeIf { isInstalled } }
            .distinctUntilChanged()
            .filterNotNull()
            .collect { reminders ->
                val properties = buildJsonObject {
                    put("enabled", reminders.enabled)
                    putJsonArray("scheduledDays") { reminders.scheduledDays.forEach(::add) }
                }
                record(TYPE_REMINDER_STATE, properties.toString())
            }
    }

    private suspend fun record(type: String, properties: String) {
        runCatchingCancellable { engagementDao.recordEvent(type, properties, newId(), utcNowIsoMillis()) }
            .onFailure(crashReporter::recordException)
    }

    // 전송은 이 루프 하나뿐이라 한 설치의 batch가 겹치지 않는다.
    private suspend fun sendWhenRequested(): Unit = coroutineScope {
        val requests = Channel<Unit>(Channel.CONFLATED)
        merge(
            engagementDao.observeCursor().retryOnError(crashReporter::recordException).map {},
            pushRegistration.registrations.map {},
            tokenManager.userId.map {},
        ).onEach { requests.trySend(Unit) }.launchIn(this)
        while (true) {
            requests.receive()
            if (runCatchingCancellable { onlyTodayTasksViewedPending() }.getOrDefault(false)) delay(VIEWED_BATCH_WINDOW)
            var attempt = 0
            while (true) {
                runCatchingCancellable { engagementDao.trimTo(MAX_QUEUE) }.onFailure(crashReporter::recordException)
                val error = runCatchingCancellable { flush() }.exceptionOrNull() ?: break
                // 등록 전이다 — 등록 성공 신호가 다시 보낸다.
                if (error is HttpResponseException && error.errorCode() == PROBLEM_INSTALLATION_NOT_FOUND) break
                // 오프라인·429는 기록하지 않는다 — 재시도 간격마다 쌓인다.
                if (error !is IOException && error !is TooManyRequestsException) crashReporter.recordException(error)
                delay(retryDelay(error, attempt++))
            }
        }
    }

    private suspend fun onlyTodayTasksViewedPending(): Boolean {
        val pending = engagementDao.getPending(MAX_BATCH)
        return pending.isNotEmpty() && pending.all { it.type == TYPE_TODAY_TASKS_VIEWED }
    }

    internal suspend fun flush() {
        val accountId = tokenManager.userId.value ?: return
        val installationId = store.currentId() ?: return
        // 계정 전환 직후 앞 계정의 설치 id로 보내면 409다 — 지금 계정이 등록할 때까지 기다린다.
        if (store.tokenOwner() != accountId) return
        engagementDao.adoptInstallation(installationId)
        while (true) {
            val events = engagementDao.getPending(MAX_BATCH)
            if (events.isEmpty()) return
            val response = remote.postBatch(
                accountId,
                EngagementBatchRequestDto(installationId, events.map { it.toDto() }),
            )
            val byId = events.associateBy { it.eventId }
            val accepted = response.acceptedEventIds.filter { it in byId }
            if (accepted.isNotEmpty()) engagementDao.delete(accepted)
            val rejected = response.rejected.filter { it.eventId in byId }
            rejected.forEach { rejection ->
                val eventId = checkNotNull(rejection.eventId)
                val reason = rejection.reason ?: "unknown"
                engagementDao.markRejected(eventId, reason)
                crashReporter.recordException(
                    IllegalStateException("engagement event rejected: type=${byId.getValue(eventId).type} reason=$reason"),
                )
            }
            // 서버가 아무것도 판정하지 않은 묶음을 되풀이해 보내지 않는다.
            if (accepted.isEmpty() && rejected.isEmpty()) return
        }
    }

    private fun retryDelay(error: Throwable, attempt: Int): Duration {
        (error as? TooManyRequestsException)?.retryAfterSeconds?.let { return it.seconds }
        val backoff = minOf(FIRST_BACKOFF * (1 shl attempt.coerceAtMost(5)), MAX_BACKOFF)
        return backoff + Random.nextLong(5_000).milliseconds
    }
}

private fun newId(): String = UUID.randomUUID().toString()

private fun EngagementEventEntity.toDto() = EngagementEventDto(
    eventId = eventId,
    sequence = sequence,
    type = type,
    occurredAt = occurredAt,
    properties = Json.parseToJsonElement(properties).jsonObject,
)
