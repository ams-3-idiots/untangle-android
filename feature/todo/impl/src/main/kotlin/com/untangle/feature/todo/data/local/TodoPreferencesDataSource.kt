package com.untangle.feature.todo.data.local

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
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
internal class TodoPreferencesDataSource(private val dataStore: DataStore<Preferences>) : CacheCleaner {

    @Inject
    constructor(factory: PreferencesStoreFactory) : this(
        factory.create(
            FILE,
            KeyHandoff(SharedStore.User, setOf(FEEDBACK_PROMPT_DAY, FEEDBACK_PROMPT_CLOSED, DONE_HIDDEN)),
        ),
    )

    /** 요청 시트를 마지막으로 띄운 논리적 날짜('YYYY-MM-DD'); null = 아직 띄운 적 없음. */
    val feedbackPromptDay: Flow<String?> = dataStore.dataOrEmpty()
        .map { prefs -> prefs[FEEDBACK_PROMPT_DAY] }
        .distinctUntilChanged()

    suspend fun setFeedbackPromptDay(day: String) {
        dataStore.edit { prefs -> prefs[FEEDBACK_PROMPT_DAY] = day }
    }

    /** 종결 마커 — 보냈거나, 두 번째 노출까지 지나갔으면 true. 이후 다시 청하지 않는다. */
    val feedbackPromptClosed: Flow<Boolean> = dataStore.dataOrEmpty()
        .map { prefs -> prefs[FEEDBACK_PROMPT_CLOSED] ?: false }
        .distinctUntilChanged()

    suspend fun setFeedbackPromptClosed() {
        dataStore.edit { prefs -> prefs[FEEDBACK_PROMPT_CLOSED] = true }
    }

    val doneHidden: Flow<Boolean> = dataStore.dataOrEmpty()
        .map { prefs -> prefs[DONE_HIDDEN] ?: false }
        .distinctUntilChanged()

    suspend fun setDoneHidden(hidden: Boolean) {
        dataStore.edit { prefs -> prefs[DONE_HIDDEN] = hidden }
    }

    val reviewPrompted: Flow<Boolean> = dataStore.dataOrEmpty()
        .map { prefs -> prefs[REVIEW_PROMPTED] ?: false }
        .distinctUntilChanged()

    suspend fun setReviewPrompted() {
        dataStore.edit { prefs -> prefs[REVIEW_PROMPTED] = true }
    }

    override suspend fun clear() {
        dataStore.edit { prefs -> prefs.clear() }
    }

    private companion object {
        const val FILE = "untangle_todo"
        val FEEDBACK_PROMPT_DAY = stringPreferencesKey("feedbackPromptDay")
        val FEEDBACK_PROMPT_CLOSED = booleanPreferencesKey("feedbackPromptClosed")
        val DONE_HIDDEN = booleanPreferencesKey("todoDoneHidden")
        val REVIEW_PROMPTED = booleanPreferencesKey("reviewPrompted")
    }
}
