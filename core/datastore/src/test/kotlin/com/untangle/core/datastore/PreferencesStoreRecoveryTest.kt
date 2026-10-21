package com.untangle.core.datastore

import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import com.google.common.truth.Truth.assertThat
import com.untangle.core.cache.CacheCleaner
import com.untangle.core.cache.StoreRecovery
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

class PreferencesStoreRecoveryTest {

    @get:Rule
    val temporaryFolder = TemporaryFolder()

    @Test
    fun `failed cleanup is replayed after closing DataStore and preserves privacy and installation data`() = runTest {
        val accountFile = File(temporaryFolder.root, "untangle_todo.preferences_pb")
        val privacyFile = File(temporaryFolder.root, "untangle_privacy.preferences_pb")
        val installFile = File(temporaryFolder.root, "untangle_install.preferences_pb")
        val recovery = newRecovery()
        recovery.recoverBeforeOpen()
        val oldJob = SupervisorJob()
        try {
            val oldScope = CoroutineScope(Dispatchers.IO + oldJob)
            val account = PreferenceDataStoreFactory.create(scope = oldScope) { accountFile }
            val privacy = PreferenceDataStoreFactory.create(scope = oldScope) { privacyFile }
            val install = PreferenceDataStoreFactory.create(scope = oldScope) { installFile }
            account.edit { it[ACCOUNT_VALUE] = "old-account" }
            privacy.edit { it[PRIVACY_ENABLED] = false }
            install.edit { it[SEEDED_DAY] = "2026-10-21" }
            recovery.beginSessionCleanup()
            val failure = IOException("cleanup failed")

            val result = runCatching {
                recovery.cleaner(
                    "untangle_todo",
                    listOf(accountFile, File("${accountFile.path}.tmp")),
                    CacheCleaner { throw failure },
                ).clear()
            }

            assertThat(result.exceptionOrNull()).isSameInstanceAs(failure)
            assertThat(recovery.hasPendingSessionCleanup()).isTrue()
            assertThat(account.data.first().asMap()).containsExactly(ACCOUNT_VALUE, "old-account")
        } finally {
            oldJob.cancelAndJoin()
        }
        assertThat(accountFile.length()).isGreaterThan(0L)

        val restartedRecovery = newRecovery()
        restartedRecovery.recoverBeforeOpen()

        val newJob = SupervisorJob()
        try {
            val newScope = CoroutineScope(Dispatchers.IO + newJob)
            val account = PreferenceDataStoreFactory.create(scope = newScope) {
                accountFile.also(restartedRecovery::throwIfResetFailed)
            }
            val privacy = PreferenceDataStoreFactory.create(scope = newScope) { privacyFile }
            val install = PreferenceDataStoreFactory.create(scope = newScope) { installFile }
            assertThat(account.data.first().asMap()).isEmpty()
            assertThat(privacy.data.first().asMap()).containsExactly(PRIVACY_ENABLED, false)
            assertThat(install.data.first().asMap()).containsExactly(SEEDED_DAY, "2026-10-21")
            account.edit { it[ACCOUNT_VALUE] = "new-account" }
            assertThat(account.data.first().asMap()).containsExactly(ACCOUNT_VALUE, "new-account")
            assertThat(restartedRecovery.hasPendingSessionCleanup()).isTrue()
            restartedRecovery.completeSessionCleanup()
            assertThat(newRecovery().hasPendingSessionCleanup()).isFalse()
        } finally {
            newJob.cancelAndJoin()
        }
    }

    @Test
    fun `restart without a cleanup marker preserves persisted preferences`() = runTest {
        val accountFile = File(temporaryFolder.root, "untangle_todo.preferences_pb")
        newRecovery().recoverBeforeOpen()
        val oldJob = SupervisorJob()
        try {
            val account = PreferenceDataStoreFactory.create(
                scope = CoroutineScope(Dispatchers.IO + oldJob),
            ) { accountFile }
            account.edit { it[ACCOUNT_VALUE] = "existing-account" }
        } finally {
            oldJob.cancelAndJoin()
        }

        val restartedRecovery = newRecovery()
        restartedRecovery.recoverBeforeOpen()

        val newJob = SupervisorJob()
        try {
            val reopened = PreferenceDataStoreFactory.create(
                scope = CoroutineScope(Dispatchers.IO + newJob),
            ) { accountFile.also(restartedRecovery::throwIfResetFailed) }
            assertThat(reopened.data.first().asMap()).containsExactly(ACCOUNT_VALUE, "existing-account")
            assertThat(restartedRecovery.hasPendingSessionCleanup()).isFalse()
        } finally {
            newJob.cancelAndJoin()
        }
    }

    private fun newRecovery() = StoreRecovery(
        dataDirectory = temporaryFolder.root,
        journalDirectory = File(temporaryFolder.root, "recovery"),
    )

    private companion object {
        val ACCOUNT_VALUE = stringPreferencesKey("feedbackShown")
        val PRIVACY_ENABLED = booleanPreferencesKey("sessionReplayEnabled")
        val SEEDED_DAY = stringPreferencesKey("sampleSeededDay")
    }
}
