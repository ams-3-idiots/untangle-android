package com.untangle.feature.widget.data.local

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import com.untangle.core.datastore.PreferencesStoreFactory
import com.untangle.core.datastore.dataOrEmpty
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.first

/** 설치 수명 — 붙어 있는 위젯은 로그아웃과 무관해 어느 경로도 지우지 않는다. */
@Singleton
internal class WidgetPreferencesDataSource(private val dataStore: DataStore<Preferences>) {

    @Inject
    constructor(factory: PreferencesStoreFactory) : this(factory.create(FILE))

    /** 읽기 실패는 false — 빈 값을 한 번 더 설정할 뿐이다. */
    suspend fun isWidgetCountCleared(): Boolean = dataStore.dataOrEmpty().first()[WIDGET_COUNT_CLEARED] ?: false

    suspend fun markWidgetCountCleared() {
        dataStore.edit { prefs -> prefs[WIDGET_COUNT_CLEARED] = true }
    }

    private companion object {
        const val FILE = "untangle_widget"
        val WIDGET_COUNT_CLEARED = booleanPreferencesKey("widgetCountCleared")
    }
}
