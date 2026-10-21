package com.untangle.core.datastore

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStoreFile
import com.google.common.truth.Truth.assertThat
import com.untangle.core.cache.StoreRecovery
import com.untangle.core.datastore.di.DataStoreModule
import io.mockk.coEvery
import io.mockk.every
import io.mockk.mockk
import java.io.File
import java.io.IOException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class LegacyUserCleanerTest {
    @get:Rule
    val temporaryFolder = TemporaryFolder()

    private fun context(): Context = mockk<Context>().also { context ->
        every { context.applicationContext } returns context
        every { context.filesDir } returns File(temporaryFolder.root, "files")
    }

    private fun recovery() = StoreRecovery(temporaryFolder.root, File(temporaryFolder.root, "recovery"))
        .apply { recoverBeforeOpen() }

    @Test
    fun `registered cleaner removes legacy feature keys even without token keys`() = runTest {
        val context = context()
        val job = SupervisorJob()
        try {
            val user = PreferenceDataStoreFactory.create(scope = CoroutineScope(Dispatchers.IO + job)) {
                context.preferencesDataStoreFile("untangle_user")
            }
            user.edit { it[stringPreferencesKey("feedbackPromptDay")] = "old-account" }
            val recovery = recovery()
            recovery.beginSessionCleanup()

            DataStoreModule.providesLegacyUserCleaner(context, user, recovery).clear()

            assertThat(user.data.first().asMap()).isEmpty()
            recovery.completeSessionCleanup()
            assertThat(recovery.hasPendingSessionCleanup()).isFalse()
        } finally {
            job.cancelAndJoin()
        }
    }

    @Test
    fun `legacy source write failure records source for next process reset`() = runTest {
        val context = context()
        val file = context.preferencesDataStoreFile("untangle_user")
        check(file.parentFile?.mkdirs() == true)
        file.writeText("legacy feature data without token keys")
        val user = mockk<DataStore<Preferences>>()
        coEvery { user.updateData(any()) } throws IOException("legacy write failed")
        val recovery = recovery()
        recovery.beginSessionCleanup()

        val failure = runCatching {
            DataStoreModule.providesLegacyUserCleaner(context, user, recovery).clear()
        }
        assertThat(failure.exceptionOrNull()).isInstanceOf(IOException::class.java)
        assertThat(file.exists()).isTrue()
        assertThat(recovery.hasPendingSessionCleanup()).isTrue()

        recovery()
        assertThat(file.exists()).isFalse()
    }
}
