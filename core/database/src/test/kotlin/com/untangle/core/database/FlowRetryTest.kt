package com.untangle.core.database

import app.cash.turbine.test
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Test
import java.io.IOException
import kotlin.time.Duration.Companion.seconds

/** `Flow.catch` 구현이면 첫 테스트가 반드시 실패한다 — 대체값 뒤 flow 가 완료돼 이후 방출이 영구히 잠긴다. */
@OptIn(ExperimentalCoroutinesApi::class)
class FlowRetryTest {

    private val errors = mutableListOf<Throwable>()

    @Test
    fun failure_isNotTerminal_laterEmissionsStillArrive() = runTest {
        val source = ScriptedSource(emitThenFail<Int>(), emitThenHang(1))

        source.flow.retryOnError(errors::add).test(timeout = 5.seconds) {
            assertThat(awaitItem()).isEqualTo(1)
            expectNoEvents()
            cancelAndIgnoreRemainingEvents()
        }
        assertThat(source.attemptCount).isEqualTo(2)
    }

    @Test
    fun failure_isReportedOnceWithTheSameInstance() = runTest {
        val failure = IOException("read failed")
        val source = ScriptedSource(flow<Int> { throw failure }, emitThenHang(1))

        source.flow.retryOnError(errors::add).test(timeout = 5.seconds) {
            awaitItem()
            cancelAndIgnoreRemainingEvents()
        }
        assertThat(errors).hasSize(1)
        assertThat(errors[0]).isSameInstanceAs(failure)
    }

    @Test
    fun resubscription_neverInjectsAReplacementValue() = runTest {
        val source = ScriptedSource(emitThenFail(1, 2), emitThenFail(3), emitThenHang(4))

        source.flow.retryOnError(errors::add).test(timeout = 5.seconds) {
            assertThat(awaitItem()).isEqualTo(1)
            assertThat(awaitItem()).isEqualTo(2)
            assertThat(awaitItem()).isEqualTo(3)
            assertThat(awaitItem()).isEqualTo(4)
            expectNoEvents()
            cancelAndIgnoreRemainingEvents()
        }
        assertThat(source.attemptCount).isEqualTo(3)
    }

    @Test
    fun collectorCancelledWhileSourceSuspended_isNotReported() = runTest {
        val source = ScriptedSource(emitThenHang<Int>())
        val job = launch { source.flow.retryOnError(errors::add).collect {} }

        runCurrent()
        job.cancelAndJoin()

        assertThat(errors).isEmpty()
        assertThat(source.attemptCount).isEqualTo(1)
    }

    @Test
    fun collectorCancelledDuringBackoff_addsNoReportAndNoRetry() = runTest {
        val failure = IOException("read failed")
        val source = ScriptedSource(flow<Int> { throw failure })
        val job = launch { source.flow.retryOnError(errors::add).collect {} }

        runCurrent()
        job.cancelAndJoin()

        assertThat(errors).containsExactly(failure)
        assertThat(source.attemptCount).isEqualTo(1)
    }

    @Test
    fun cancellationFromTheSource_isNeitherReportedNorRetried() = runTest {
        val source = ScriptedSource(flow<Int> { throw CancellationException("cancelled") })
        val job = launch { source.flow.retryOnError(errors::add).collect {} }

        job.join()

        assertThat(errors).isEmpty()
        assertThat(source.attemptCount).isEqualTo(1)
    }

    @Test
    fun error_propagatesWithoutReportOrRetry() = runTest {
        val source = ScriptedSource(flow<Int> { throw StackOverflowError() })

        val thrown = runCatching { source.flow.retryOnError(errors::add).collect {} }.exceptionOrNull()

        assertThat(thrown).isInstanceOf(StackOverflowError::class.java)
        assertThat(errors).isEmpty()
        assertThat(source.attemptCount).isEqualTo(1)
    }

    @Test
    fun backoff_doublesFrom500ms_andStaysAtThe30sCap() = runTest {
        val attemptTimes = mutableListOf<Long>()
        val source = flow<Int> {
            attemptTimes += testScheduler.currentTime
            if (attemptTimes.size < TOTAL_ATTEMPTS) throw IOException("read failed") else awaitCancellation()
        }
        val job = launch { source.retryOnError(errors::add).collect {} }

        advanceUntilIdle()
        job.cancelAndJoin()

        assertThat(attemptTimes[8]).isEqualTo(91_500L)
        val gaps = attemptTimes.zipWithNext { earlier, later -> later - earlier }
        assertThat(gaps).isEqualTo(listOf(500L, 1_000L, 2_000L, 4_000L, 8_000L, 16_000L) + List(TOTAL_ATTEMPTS - 7) { 30_000L })
    }

    private companion object {
        // 64번째 시도에서 shl 이 한 바퀴 돌아, 지수를 자르지 않으면 지연이 500ms 로 되돌아온다.
        const val TOTAL_ATTEMPTS = 70
    }
}

private fun <T> emitThenFail(vararg values: T): Flow<T> = flow {
    values.forEach { emit(it) }
    throw IOException("read failed")
}

private fun <T> emitThenHang(vararg values: T): Flow<T> = flow {
    values.forEach { emit(it) }
    awaitCancellation()
}

private class ScriptedSource<T>(private vararg val attempts: Flow<T>) {
    var attemptCount = 0
        private set

    val flow: Flow<T> = flow {
        // Error 라 재시도되지 않는다 — 스크립트가 바닥난 재시도 폭주가 곧바로 실패로 드러난다.
        val script = attempts.getOrNull(attemptCount++) ?: throw AssertionError("unexpected attempt #$attemptCount")
        emitAll(script)
    }
}
