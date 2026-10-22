package com.untangle.feature.plan.data.local

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.MutablePreferences
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import com.untangle.core.cache.CacheCleaner
import com.untangle.core.datastore.KeyHandoff
import com.untangle.core.datastore.PreferencesStoreFactory
import com.untangle.core.datastore.SharedStore
import com.untangle.core.datastore.dataOrEmpty
import com.untangle.feature.plan.domain.model.PlanListSection
import com.untangle.feature.plan.domain.model.PlanViewMode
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

    val viewMode: Flow<PlanViewMode> = dataStore.dataOrEmpty()
        .map { prefs -> if (prefs[VIEW_MODE] == VIEW_MODE_LIST) PlanViewMode.LIST else PlanViewMode.CALENDAR }
        .distinctUntilChanged()

    suspend fun setViewMode(mode: PlanViewMode) {
        dataStore.edit { prefs ->
            prefs[VIEW_MODE] = when (mode) {
                PlanViewMode.CALENDAR -> VIEW_MODE_CALENDAR
                PlanViewMode.LIST -> VIEW_MODE_LIST
            }
        }
    }

    val collapsedListSections: Flow<Set<PlanListSection>> = dataStore.dataOrEmpty()
        .map { prefs ->
            PlanListSection.entries.filterTo(mutableSetOf()) { section ->
                prefs[section.collapsedKey()] ?: (section in PlanListSection.DEFAULT_COLLAPSED)
            }
        }
        .distinctUntilChanged()

    // 뒤집기는 edit 안에서 읽는다 — 관찰이 반영되기 전에 두 번 눌러도 두 번 뒤집힌다.
    suspend fun toggleListSectionCollapsed(section: PlanListSection) {
        dataStore.edit { prefs ->
            val key = section.collapsedKey()
            prefs[key] = !(prefs[key] ?: (section in PlanListSection.DEFAULT_COLLAPSED))
        }
    }

    val expandedTaskIds: Flow<Set<String>> = dataStore.dataOrEmpty()
        .map { prefs -> prefs[EXPANDED_TASK_IDS].orEmpty() }
        .distinctUntilChanged()

    suspend fun toggleTaskExpanded(taskId: String) {
        dataStore.edit { prefs ->
            val ids = prefs[EXPANDED_TASK_IDS].orEmpty()
            prefs.writeExpanded(if (taskId in ids) ids - taskId else ids + taskId)
        }
    }

    // 빼기만 하고 키가 없으면 쓰지 않는다 — 세션 폐기가 파일을 비운 뒤 늦게 온 관찰 결과가 옛 계정의 id를 되살리지 않는다.
    suspend fun removeExpandedTaskIds(taskIds: Set<String>) {
        dataStore.edit { prefs ->
            val ids = prefs[EXPANDED_TASK_IDS] ?: return@edit
            prefs.writeExpanded(ids - taskIds)
        }
    }

    override suspend fun clear() {
        dataStore.edit { prefs -> prefs.clear() }
    }

    private fun MutablePreferences.writeExpanded(ids: Set<String>) {
        if (ids.isEmpty()) remove(EXPANDED_TASK_IDS) else this[EXPANDED_TASK_IDS] = ids
    }

    private companion object {
        const val FILE = "untangle_plan"
        val ANYTIME_COLLAPSED = booleanPreferencesKey("planAnytimeCollapsed")
        val VIEW_MODE = stringPreferencesKey("planViewMode")
        const val VIEW_MODE_CALENDAR = "calendar"
        const val VIEW_MODE_LIST = "list"
        val LIST_ANYTIME_COLLAPSED = booleanPreferencesKey("planListAnytimeCollapsed")
        val LIST_PLANNED_COLLAPSED = booleanPreferencesKey("planListPlannedCollapsed")
        val LIST_DONE_COLLAPSED = booleanPreferencesKey("planListDoneCollapsed")
        val EXPANDED_TASK_IDS = stringSetPreferencesKey("planExpandedTaskIds")

        fun PlanListSection.collapsedKey(): Preferences.Key<Boolean> = when (this) {
            PlanListSection.ANYTIME -> LIST_ANYTIME_COLLAPSED
            PlanListSection.PLANNED -> LIST_PLANNED_COLLAPSED
            PlanListSection.DONE -> LIST_DONE_COLLAPSED
        }
    }
}
