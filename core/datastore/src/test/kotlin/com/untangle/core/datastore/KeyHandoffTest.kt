package com.untangle.core.datastore

import androidx.datastore.core.DataMigration
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class KeyHandoffTest {

    private companion object {
        val MOVED_STRING = stringPreferencesKey("movedString")
        val MOVED_BOOLEAN = booleanPreferencesKey("movedBoolean")
        val STAYS = stringPreferencesKey("stays")
    }

    @get:Rule
    val tempFolder = TemporaryFolder()

    private lateinit var storeScope: CoroutineScope
    private lateinit var old: DataStore<Preferences>

    @Before
    fun setUp() {
        storeScope = CoroutineScope(Dispatchers.IO + SupervisorJob())
        old = store("old.preferences_pb")
    }

    @After
    fun tearDown() {
        storeScope.cancel()
    }

    private fun store(
        name: String,
        migrations: List<DataMigration<Preferences>> = emptyList(),
    ): DataStore<Preferences> = PreferenceDataStoreFactory.create(scope = storeScope, migrations = migrations) {
        File(tempFolder.root, name)
    }

    private fun handoffStore(): DataStore<Preferences> =
        store("new.preferences_pb", listOf(keyHandoff(old, setOf(MOVED_STRING, MOVED_BOOLEAN))))

    @Test
    fun listedKeysMoveToNewFileAndLeaveOldFile_unlistedKeysStay() = runTest {
        old.edit {
            it[MOVED_STRING] = "value"
            it[MOVED_BOOLEAN] = true
            it[STAYS] = "old-only"
        }

        val new = handoffStore().data.first()

        assertThat(new[MOVED_STRING]).isEqualTo("value")
        assertThat(new[MOVED_BOOLEAN]).isTrue()
        assertThat(new[STAYS]).isNull()
        val remaining = old.data.first()
        assertThat(remaining[MOVED_STRING]).isNull()
        assertThat(remaining[MOVED_BOOLEAN]).isNull()
        assertThat(remaining[STAYS]).isEqualTo("old-only")
    }

    @Test
    fun keyAlreadyInNewFile_isNotOverwrittenByTheOldValue() = runTest {
        val seedScope = CoroutineScope(Dispatchers.IO + SupervisorJob())
        PreferenceDataStoreFactory.create(scope = seedScope) { File(tempFolder.root, "new.preferences_pb") }
            .edit { it[MOVED_STRING] = "newer" }
        seedScope.cancel() // 같은 파일에 DataStore가 둘 열려 있으면 안 된다.
        old.edit {
            it[MOVED_STRING] = "older"
            it[MOVED_BOOLEAN] = true
        }

        val prefs = handoffStore().data.first()

        assertThat(prefs[MOVED_STRING]).isEqualTo("newer")
        assertThat(prefs[MOVED_BOOLEAN]).isTrue()
        assertThat(old.data.first().asMap()).isEmpty()
    }

    @Test
    fun nothingListedInOldFile_leavesNewFileEmptyAndOldFileUnchanged() = runTest {
        old.edit { it[STAYS] = "old-only" }

        val new = handoffStore().data.first()

        assertThat(new.asMap()).isEmpty()
        assertThat(old.data.first().asMap()).containsExactly(STAYS, "old-only")
    }
}
