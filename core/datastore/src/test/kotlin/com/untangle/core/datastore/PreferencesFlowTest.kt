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
 * [dataOrEmpty] 의 실패 복구 계약 — 이 모듈의 모든 prefs flow 가 통과하는 단일 지점이다.
 *
 * 고정하는 불변식: 읽기 [IOException] 은 **종결이 아니다**. `Flow.catch` 는 대체값을 흘린 뒤 flow 를
 * 완료시켜, 한 번의 읽기 실패가 이후 모든 방출을 영구히 잠근다 — 세션 스토어에서는 로그아웃
 * `clear()` 가 관찰자에게 닿지 못해 **로그아웃이 무음으로 실패**한다. 아래 첫 테스트는 그 회귀를
 * 직접 잡는다(`catch` 구현에서는 반드시 실패한다).
 */
class PreferencesFlowTest {

    private val marker = stringPreferencesKey("marker")

    /** 읽기 실패 뒤에도 **후속 방출이 도착한다** — H3 회귀의 핵심 단언. */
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
            // 실패는 안전 기본값(빈 prefs)으로 강등되고,
            assertThat(awaitItem().asMap()).isEmpty()
            // 관찰은 계속된다 — 이 항목이 오지 않으면 로그아웃이 무음으로 실패한다.
            assertThat(awaitItem()[marker]).isEqualTo("after")
            awaitComplete()
        }
        assertThat(store.attemptCount).isEqualTo(2)
    }

    /** 첫 읽기부터 실패해도 빈 prefs 로 강등된다(소비자가 각자의 기본값으로 매핑). */
    @Test
    fun readFailure_degradesToEmptyPreferences() = runTest {
        val store = ScriptedDataStore(listOf(failingRead(), hangingRead()))

        store.dataOrEmpty().test(timeout = 5.seconds) {
            assertThat(awaitItem().asMap()).isEmpty()
            cancelAndIgnoreRemainingEvents()
        }
    }

    /** 실패가 반복돼도 재시도는 한 번으로 끝나지 않는다 — 결국 읽히면 실제 값이 도착한다. */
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

    /**
     * IO 가 아닌 예외는 삼키지 않는다 — 강등은 "파일을 못 읽었다"에만 해당하고, 프로그래밍 오류를
     * 빈 스토어로 위장하면 안 된다(재시도도 하지 않는다).
     */
    @Test
    fun nonIoException_propagatesWithoutRetrying() = runTest {
        val store = ScriptedDataStore(listOf(failingRead(IllegalStateException("bug"))))

        store.dataOrEmpty().test(timeout = 5.seconds) {
            assertThat(awaitError()).isInstanceOf(IllegalStateException::class.java)
        }
        assertThat(store.attemptCount).isEqualTo(1)
    }
}
