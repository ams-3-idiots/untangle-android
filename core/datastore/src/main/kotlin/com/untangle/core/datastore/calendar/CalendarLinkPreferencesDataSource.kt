package com.untangle.core.datastore.calendar

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import com.untangle.core.datastore.PreferencesStoreFactory
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.retryWhen
import java.io.IOException
import javax.inject.Inject
import javax.inject.Singleton

/** 이 기기가 연결한 캘린더. 값의 뜻은 `core:calendar`의 `CalendarInfo`와 같다. */
data class LinkedCalendar(
    val accountName: String,
    val accountType: String,
    val calendarSyncId: String?,
    val deviceCalendarId: Long,
)

/** 이 기기의 캘린더 연결. 읽는 모듈은 `:sync`이고, 연결을 쓰는 화면은 연동 켜기·캘린더 고르기가 더한다. */
@Singleton
class CalendarLinkPreferencesDataSource(private val dataStore: DataStore<Preferences>) {

    @Inject
    internal constructor(factory: PreferencesStoreFactory) : this(factory.create(FILE))

    /**
     * 연결하지 않았거나 연동을 껐으면 null이다. 읽기 오류는 빈 값으로 내보내지 않고 다시 읽는다:
     * 빈 값은 연동을 끈 것으로 읽혀 사본 표가 지워진다.
     */
    val linkedCalendar: Flow<LinkedCalendar?> = dataStore.data
        .retryWhen { cause, _ -> (cause is IOException).also { if (it) delay(RETRY_DELAY_MS) } }
        .map { prefs ->
            val accountName = prefs[ACCOUNT_NAME] ?: return@map null
            val accountType = prefs[ACCOUNT_TYPE] ?: return@map null
            val deviceCalendarId = prefs[DEVICE_CALENDAR_ID] ?: return@map null
            LinkedCalendar(accountName, accountType, prefs[CALENDAR_SYNC_ID], deviceCalendarId)
        }
        .distinctUntilChanged()

    suspend fun clear() {
        dataStore.edit { prefs -> prefs.clear() }
    }

    private companion object {
        const val FILE = "untangle_calendar_link"
        const val RETRY_DELAY_MS = 500L
        val ACCOUNT_NAME = stringPreferencesKey("accountName")
        val ACCOUNT_TYPE = stringPreferencesKey("accountType")
        val CALENDAR_SYNC_ID = stringPreferencesKey("calendarSyncId")
        val DEVICE_CALENDAR_ID = longPreferencesKey("deviceCalendarId")
    }
}
