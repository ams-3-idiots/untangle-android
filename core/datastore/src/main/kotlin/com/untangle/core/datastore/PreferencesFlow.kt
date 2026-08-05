package com.untangle.core.datastore

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.emptyPreferences
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.retryWhen
import java.io.IOException

/**
 * [DataStore.data] with read failures made **non-terminal**: an [IOException] degrades to
 * [emptyPreferences] — each caller maps that to its own safe default — and collection then
 * resumes, so every later write still reaches the observer.
 *
 * `Flow.catch` must not be used here: it emits the fallback and **completes** the flow. A single
 * transient read failure would silence the store for the rest of the process, and the auth gate
 * observing [com.untangle.core.datastore.session.SessionPreferencesDataSource] would never see the
 * logout `clear()` it is waiting for — logout would do nothing, with no error anywhere.
 */
internal fun DataStore<Preferences>.dataOrEmpty(): Flow<Preferences> = data
    .retryWhen { throwable, _ ->
        if (throwable is IOException) {
            emit(emptyPreferences())
            // 재수집 전 간격. 읽기가 계속 실패하는 스토어에서 재시도가 즉시 반복되면 CPU를 태운다.
            delay(RETRY_DELAY_MS)
            true
        } else {
            false
        }
    }

private const val RETRY_DELAY_MS = 500L
