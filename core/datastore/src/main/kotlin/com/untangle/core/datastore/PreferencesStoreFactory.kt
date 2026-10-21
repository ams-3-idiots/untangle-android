package com.untangle.core.datastore

import android.content.Context
import com.untangle.core.cache.CacheCleaner
import com.untangle.core.cache.StoreRecovery
import java.io.File
import androidx.datastore.core.DataMigration
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.preferencesDataStoreFile
import com.untangle.core.datastore.di.DataStoreModule
import com.untangle.core.datastore.di.InstallDataStore
import com.untangle.core.datastore.di.SettingsDataStore
import com.untangle.core.datastore.di.UserDataStore
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.first

/** 키를 피처 파일로 넘겨주는 공용 파일. 공용 파일의 `DataStore`는 피처에 노출하지 않는다. */
enum class SharedStore { User, Settings, Install }

/** [from] 파일에 있던 [keys]를 새 파일로 옮긴다. */
class KeyHandoff(val from: SharedStore, val keys: Set<Preferences.Key<*>>)

/**
 * 피처가 소유하는 키 파일을 만든다. 한 파일은 [create]를 **한 번만** 부른다 — 같은 파일에 `DataStore`가
 * 둘 열리면 DataStore가 던진다. 그래서 호출자는 `@Singleton` 하나다.
 */
@Singleton
class PreferencesStoreFactory @Inject internal constructor(
    @ApplicationContext private val context: Context,
    private val recovery: StoreRecovery,
    @UserDataStore private val user: DataStore<Preferences>,
    @SettingsDataStore private val settings: DataStore<Preferences>,
    @InstallDataStore private val install: DataStore<Preferences>,
) {

    fun create(
        name: String,
        handoff: KeyHandoff? = null,
        corruptionReplacement: Preferences = emptyPreferences(),
        recoverable: Boolean = false,
    ): DataStore<Preferences> =
        PreferenceDataStoreFactory.create(
            corruptionHandler = DataStoreModule.replaceCorruptedStore(corruptionReplacement),
            migrations = listOfNotNull(handoff?.let { keyHandoff(sourceOf(it.from), it.keys) }),
        ) {
            context.preferencesDataStoreFile(name).also { file ->
                if (recoverable) recovery.throwIfResetFailed(file)
            }
        }

    fun recoverableCleaner(name: String, delegate: CacheCleaner): CacheCleaner {
        val file = context.preferencesDataStoreFile(name)
        return recovery.cleaner(name, listOf(file, File("${file.path}.tmp")), delegate)
    }

    private fun sourceOf(store: SharedStore) = when (store) {
        SharedStore.User -> user
        SharedStore.Settings -> settings
        SharedStore.Install -> install
    }
}

/**
 * 공용 파일에 키가 남아 있는 동안만 돈다. 새 파일에 이미 있는 키는 덮어쓰지 않는다 — [DataMigration.cleanUp]이
 * 실패해 다음 실행에 다시 돌아도 그 사이의 새 쓰기를 옛 값으로 되돌리지 않는다.
 * TODO: 내부 테스터 설치가 모두 갱신되면 삭제.
 */
internal fun keyHandoff(
    source: DataStore<Preferences>,
    keys: Set<Preferences.Key<*>>,
) = object : DataMigration<Preferences> {

    override suspend fun shouldMigrate(currentData: Preferences): Boolean {
        val stored = source.data.first().asMap().keys
        return keys.any { it in stored }
    }

    override suspend fun migrate(currentData: Preferences): Preferences {
        val old = source.data.first().asMap()
        val moved = currentData.toMutablePreferences()
        for (key in keys) {
            if (key in old && key !in currentData.asMap()) {
                @Suppress("UNCHECKED_CAST")
                moved[key as Preferences.Key<Any>] = old.getValue(key)
            }
        }
        return moved.toPreferences()
    }

    override suspend fun cleanUp() {
        source.edit { prefs -> keys.forEach { prefs.remove(it) } }
    }
}
