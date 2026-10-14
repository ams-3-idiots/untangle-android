package com.untangle.feature.todo.data.repository

import com.google.common.truth.Truth.assertThat
import com.untangle.core.datastore.settings.SettingsPreferencesDataSource
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.mockk
import kotlinx.coroutines.test.runTest
import org.junit.Test

class NotificationPermissionRepositoryImplTest {
    @Test
    fun `할 일 요청도 공유 저장소의 상한 2회 예약 결과를 따른다`() = runTest {
        val settingsPreferencesDataSource = mockk<SettingsPreferencesDataSource>()
        coEvery { settingsPreferencesDataSource.tryIncrementNotificationPermissionRequestCount(2) } returnsMany listOf(true, false)
        val repository = NotificationPermissionRepositoryImpl(settingsPreferencesDataSource)

        assertThat(repository.tryRecordRequest()).isTrue()
        assertThat(repository.tryRecordRequest()).isFalse()
        coVerify(exactly = 2) { settingsPreferencesDataSource.tryIncrementNotificationPermissionRequestCount(2) }
    }
}
