package com.untangle.core.datastore

import androidx.datastore.preferences.core.preferencesOf
import androidx.datastore.preferences.core.stringPreferencesKey
import app.cash.turbine.test
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.runTest
import org.junit.Test
import java.io.IOException
import kotlin.time.Duration.Companion.seconds

/**
 * 읽기 [IOException] 은 **종결이 아니다** — `Flow.catch` 구현이면 아래 첫 테스트가 반드시 실패한다
 * (대체값을 흘린 뒤 flow 를 완료시켜, 한 번의 실패가 이후 모든 방출을 영구히 잠근다).
 */
class PreferencesFlowTest {

    private val marker = stringPreferencesKey("marker")

    @Test
    fun readFailure_isNotTerminal_laterEmissionsStillArrive() = runTest {
        val store = ScriptedDataStore(
            listOf(
                flow {
                    emit(preferencesOf(marker to "before"))
                    throw IOException("read failed")
                },
                flowOf(preferencesOf(marker to "after")),
            ),
        )

        store.dataOrEmpty().test(timeout = 5.seconds) {
            assertThat(awaitItem()[marker]).isEqualTo("before")
            assertThat(awaitItem().asMap()).isEmpty()
            // 이 항목이 오지 않으면 로그아웃이 무음으로 실패한다.
            assertThat(awaitItem()[marker]).isEqualTo("after")
            awaitComplete()
        }
        assertThat(store.attemptCount).isEqualTo(2)
    }

    @Test
    fun readFailure_degradesToEmptyPreferences() = runTest {
        val store = ScriptedDataStore(listOf(failingRead(), hangingRead()))

        store.dataOrEmpty().test(timeout = 5.seconds) {
            assertThat(awaitItem().asMap()).isEmpty()
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun repeatedReadFailures_keepRetryingUntilAReadSucceeds() = runTest {
        val store = ScriptedDataStore(
            listOf(
                failingRead(),
                failingRead(),
                flowOf(preferencesOf(marker to "recovered")),
            ),
        )

        store.dataOrEmpty().test(timeout = 5.seconds) {
            assertThat(awaitItem().asMap()).isEmpty()
            assertThat(awaitItem().asMap()).isEmpty()
            assertThat(awaitItem()[marker]).isEqualTo("recovered")
            awaitComplete()
        }
        assertThat(store.attemptCount).isEqualTo(3)
    }

    /** 강등은 "파일을 못 읽었다"에만 해당한다 — 프로그래밍 오류를 빈 스토어로 위장하지 않는다. */
    @Test
    fun nonIoException_propagatesWithoutRetrying() = runTest {
        val store = ScriptedDataStore(listOf(failingRead(IllegalStateException("bug"))))

        store.dataOrEmpty().test(timeout = 5.seconds) {
            assertThat(awaitError()).isInstanceOf(IllegalStateException::class.java)
        }
        assertThat(store.attemptCount).isEqualTo(1)
    }
}
