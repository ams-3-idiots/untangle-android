package com.untangle.feature.plan.data.local

import android.util.Log
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import com.google.common.truth.Truth.assertThat
import io.mockk.coEvery
import io.mockk.every
import io.mockk.mockk
import io.mockk.mockkStatic
import io.mockk.unmockkStatic
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.io.IOException

/** 저장 키는 wire 이름을 고정하려고 의도적으로 복제한다(바뀌면 기존 설치의 값이 조용히 사라진다). */
class PlanPreferencesDataSourceTest {

    private companion object {
        val PLAN_ANYTIME_COLLAPSED = booleanPreferencesKey("planAnytimeCollapsed")
    }

    @get:Rule
    val tempFolder = TemporaryFolder()

    private lateinit var storeScope: CoroutineScope
    private lateinit var dataStore: DataStore<Preferences>
    private lateinit var source: PlanPreferencesDataSource

    @Before
    fun setUp() {
        storeScope = CoroutineScope(Dispatchers.IO + SupervisorJob())
        dataStore = PreferenceDataStoreFactory.create(scope = storeScope) {
            File(tempFolder.root, "plan.preferences_pb")
        }
        source = PlanPreferencesDataSource(dataStore)
    }

    @After
    fun tearDown() {
        storeScope.cancel()
    }

    @Test
    fun `키가 없으면 펼쳐진 상태다`() = runTest {
        assertThat(source.anytimeCollapsed.first()).isFalse()
    }

    @Test
    fun `접힘 상태는 wire 키로 양방향 저장된다`() = runTest {
        source.setAnytimeCollapsed(true)
        assertThat(source.anytimeCollapsed.first()).isTrue()
        assertThat(dataStore.data.first()[PLAN_ANYTIME_COLLAPSED]).isTrue()

        source.setAnytimeCollapsed(false)
        assertThat(source.anytimeCollapsed.first()).isFalse()
    }

    @Test
    fun `clear는 모든 키를 비운다`() = runTest {
        source.setAnytimeCollapsed(true)

        source.clear()

        assertThat(dataStore.data.first().asMap()).isEmpty()
        assertThat(source.anytimeCollapsed.first()).isFalse()
    }

    @Test
    fun `clear는 쓰기 실패를 호출자에게 전달한다`() = runTest {
        mockkStatic(Log::class)
        every { Log.w(any(), any<String>(), any()) } returns 0
        val failing: DataStore<Preferences> = mockk {
            every { data } returns emptyFlow()
            coEvery { updateData(any()) } throws IOException("disk")
        }

        try {
            assertThat(runCatching { PlanPreferencesDataSource(failing).clear() }.isFailure).isTrue()
        } finally {
            unmockkStatic(Log::class)
        }
    }
}
