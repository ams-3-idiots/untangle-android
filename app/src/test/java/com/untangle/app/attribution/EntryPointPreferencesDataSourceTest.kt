package com.untangle.app.attribution

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.preferencesOf
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.take
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.io.IOException

/** 저장 키는 wire 이름을 고정하려고 의도적으로 복제한다(바뀌면 기존 설치의 값이 조용히 사라진다). */
class EntryPointPreferencesDataSourceTest {

    private companion object {
        val ENTRY_POINT_CAPTURED = booleanPreferencesKey("entryPointCaptured")
        val ENTRY_POINT_ATTEMPTS = intPreferencesKey("entryPointAttempts")
    }

    @get:Rule
    val tempFolder = TemporaryFolder()

    private lateinit var storeScope: CoroutineScope
    private lateinit var dataStore: DataStore<Preferences>
    private lateinit var source: EntryPointPreferencesDataSource

    @Before
    fun setUp() {
        storeScope = CoroutineScope(Dispatchers.IO + SupervisorJob())
        dataStore = PreferenceDataStoreFactory.create(scope = storeScope) {
            File(tempFolder.root, "entry_point.preferences_pb")
        }
        source = EntryPointPreferencesDataSource(dataStore)
    }

    @After
    fun tearDown() {
        storeScope.cancel()
    }

    @Test
    fun `키가 없으면 수집 전이고 시도는 0회다`() = runTest {
        assertThat(source.capture.first()).isEqualTo(EntryPointCapture(captured = false, attempts = 0))
    }

    @Test
    fun `markCaptured는 wire 키로 저장된다`() = runTest {
        source.markCaptured()

        assertThat(source.capture.first().captured).isTrue()
        assertThat(dataStore.data.first()[ENTRY_POINT_CAPTURED]).isTrue()
    }

    @Test
    fun `recordAttempt는 wire 키의 횟수를 하나씩 올린다`() = runTest {
        source.recordAttempt()
        source.recordAttempt()

        assertThat(source.capture.first().attempts).isEqualTo(2)
        assertThat(dataStore.data.first()[ENTRY_POINT_ATTEMPTS]).isEqualTo(2)
    }

    /** `true`로 강등하면 그 설치는 영영 계측되지 않는다 — `false`는 같은 값을 한 번 더 세팅할 뿐이다. */
    @Test
    fun `읽기 실패는 캡처 전으로 강등되고 이후 저장된 값이 도착한다`() = runTest {
        val store = failingOnceThen(preferencesOf(ENTRY_POINT_CAPTURED to true, ENTRY_POINT_ATTEMPTS to 1))

        assertThat(EntryPointPreferencesDataSource(store).capture.take(2).toList())
            .containsExactly(EntryPointCapture(captured = false, attempts = 0), EntryPointCapture(captured = true, attempts = 1))
            .inOrder()
    }
}

/** 첫 수집은 읽기 실패, 다음 수집부터 [then]을 내보낸다 — 파일 기반 스토어는 원할 때 읽기를 실패시킬 수 없다. */
private fun failingOnceThen(then: Preferences) = object : DataStore<Preferences> {
    private var attempts = 0

    override val data: Flow<Preferences> = flow {
        if (attempts++ == 0) throw IOException("read failed") else emit(then)
    }

    override suspend fun updateData(transform: suspend (Preferences) -> Preferences): Preferences =
        error("read-only")
}
