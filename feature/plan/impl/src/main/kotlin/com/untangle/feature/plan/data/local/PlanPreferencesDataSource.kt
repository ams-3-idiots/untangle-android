package com.untangle.feature.plan.data.local

import android.util.Log
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import com.untangle.core.cache.CacheCleaner
import com.untangle.core.datastore.KeyHandoff
import com.untangle.core.datastore.PreferencesStoreFactory
import com.untangle.core.datastore.SharedStore
import com.untangle.core.datastore.dataOrEmpty
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
internal class PlanPreferencesDataSource(private val dataStore: DataStore<Preferences>) : CacheCleaner {

    @Inject
    constructor(factory: PreferencesStoreFactory) : this(
        factory.create(FILE, KeyHandoff(SharedStore.User, setOf(ANYTIME_COLLAPSED))),
    )

    val anytimeCollapsed: Flow<Boolean> = dataStore.dataOrEmpty()
        .map { prefs -> prefs[ANYTIME_COLLAPSED] ?: false }
        .distinctUntilChanged()

    suspend fun setAnytimeCollapsed(collapsed: Boolean) {
        dataStore.edit { prefs -> prefs[ANYTIME_COLLAPSED] = collapsed }
    }

    override suspend fun clear() {
        runCatching { dataStore.edit { prefs -> prefs.clear() } }
            .onFailure { Log.w("UntanglePlan", "plan prefs wipe failed", it) }
    }

    private companion object {
        const val FILE = "untangle_plan"
        val ANYTIME_COLLAPSED = booleanPreferencesKey("planAnytimeCollapsed")
    }
}
