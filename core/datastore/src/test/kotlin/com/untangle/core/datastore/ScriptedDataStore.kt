package com.untangle.core.datastore

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import java.io.IOException
import java.util.concurrent.atomic.AtomicInteger

/**
 * 읽기를 **수집 시도별로** 스크립트한다: 시도 N은 `attempts[N]`을 수집하고, 마지막 항목이 이후 모든
 * 시도에 반복된다. 파일 기반 스토어는 원할 때 읽기를 실패시킬 수 없는데, 그 실패 경로가 바로 검증
 * 대상 계약이다.
 */
internal class ScriptedDataStore(private val attempts: List<Flow<Preferences>>) : DataStore<Preferences> {

    private val attempt = AtomicInteger()

    val attemptCount: Int get() = attempt.get()

    override val data: Flow<Preferences> = flow {
        emitAll(attempts[attempt.getAndIncrement().coerceAtMost(attempts.lastIndex)])
    }

    override suspend fun updateData(transform: suspend (Preferences) -> Preferences): Preferences =
        error("ScriptedDataStore is read-only")
}

internal fun failingRead(cause: Throwable = IOException("read failed")): Flow<Preferences> =
    flow { throw cause }

/** 강등 이후 Turbine 창을 열어 두려고 방출도 완료도 하지 않는다. */
internal fun hangingRead(): Flow<Preferences> = flow { awaitCancellation() }
