package com.untangle.core.calendar

import com.untangle.core.calendar.model.CalendarCommand
import com.untangle.core.calendar.model.CalendarCommandFailure
import com.untangle.core.calendar.model.EventKey
import com.untangle.core.calendar.model.PendingCommand
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/**
 * 기기 캘린더 쓰기를 실행 취소 시간 동안 늦춘다. 실행 취소는 쓴 것을 되살리지 않고 아직 쓰지 않은 명령을 버린다.
 * 기다리는 명령은 하나이고, 실행 취소 시간 만료·[commit]·다음 [submit] 중 먼저 오는 때에 쓴다.
 * 화면을 떠나도 쓰이도록 앱 수명 범위에서 돈다.
 */
@Singleton
class CalendarCommandQueue internal constructor(
    private val writer: CalendarProviderWriter,
    private val scope: CoroutineScope,
    private val undoWindowMillis: Long,
) {
    @Inject constructor(writer: CalendarProviderWriter) :
        this(writer, CoroutineScope(SupervisorJob() + Dispatchers.Default), UNDO_WINDOW_MS)

    // 쓰기가 안에서 IO로 suspend하므로 limitedParallelism(1)로는 사이에 다른 쓰기가 끼어든다.
    private val lock = Mutex()
    private var nextId = 0L
    private var timer: Job? = null

    private val _pending = MutableStateFlow<PendingCommand?>(null)
    val pending: StateFlow<PendingCommand?> = _pending.asStateFlow()

    private val _failures = MutableSharedFlow<CalendarCommandFailure>(extraBufferCapacity = 8)

    /** 넣은 뒤 쓰는 시점의 실패. 그 명령은 [pending]에서 걷힌다. 구독 중일 때만 전달되고, 화면을 떠난 뒤의 실패는 버린다. */
    val failures: SharedFlow<CalendarCommandFailure> = _failures.asSharedFlow()

    /**
     * 기다리던 명령을 먼저 쓰고 [command]를 기다리게 한다. 그 뒤에도 회차가 없거나 동기화가 꺼져 있으면
     * 넣지 않고 [CalendarEventNotFoundException]·[CalendarSyncDisabledException]을 던진다.
     * [pending]의 명령은 그 회차를 지금 가리키는 키를 담으므로, 넣은 명령과 키가 다를 수 있다.
     */
    suspend fun submit(command: CalendarCommand): Long = lock.withLock {
        writePending()
        // 앞 명령이 같은 반복 회차의 예외 회차를 만들었으면 부르는 쪽의 키가 낡았으므로, 지금 키로 바꿔 넣는다.
        val key = writer.lookupWritableKey(command.info, command.key)
        val pending = PendingCommand(++nextId, command.withKey(key))
        _pending.value = pending
        timer = scope.launch {
            delay(undoWindowMillis)
            commit(pending.id)
        }
        pending.id
    }

    /** 이미 썼거나 버린 명령이면 아무것도 하지 않는다. */
    suspend fun undo(id: Long): Unit = lock.withLock {
        if (_pending.value?.id != id) return@withLock
        timer?.cancel()
        _pending.value = null
    }

    suspend fun commit(id: Long): Unit = lock.withLock {
        if (_pending.value?.id == id) writePending()
    }

    suspend fun commitAllNow(): Unit = lock.withLock { writePending() }

    // 타이머가 부르면 timer.cancel()이 자기 자신을 취소하므로, 쓰기는 취소되지 않게 끝까지 간다.
    private suspend fun writePending() = withContext(NonCancellable) {
        val pending = _pending.value ?: return@withContext
        timer?.cancel()
        val failure = try {
            when (val command = pending.command) {
                is CalendarCommand.Update -> writer.updateEvent(command.info, command.change)
                is CalendarCommand.Delete -> writer.deleteEvent(command.info, command.key, command.scope)
            }
            null
        } catch (e: Exception) {
            CalendarCommandFailure(pending, e)
        }
        _pending.value = null
        failure?.let(_failures::tryEmit)
    }

    private fun CalendarCommand.withKey(key: EventKey) = when (this) {
        is CalendarCommand.Update -> copy(change = change.copy(key = key))
        is CalendarCommand.Delete -> copy(key = key)
    }

    private companion object {
        // ponytail: 앱 스낵바 표시 시간(UntangleSnackbar 3초)과 같다. 접근성 설정이 스낵바를 늘리면 스낵바가 떠 있는 동안 쓰여
        // 실행 취소가 아무것도 하지 않는다. 그 경우가 문제 되면 부르는 쪽이 늘어난 시간을 넘기게 한다.
        const val UNDO_WINDOW_MS = 3_000L
    }
}
