package com.untangle.feature.notification.data.local

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import com.untangle.core.datastore.PreferencesStoreFactory
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
internal class NotificationDataStore(private val dataStore: DataStore<Preferences>) {

    @Inject
    constructor(factory: PreferencesStoreFactory) : this(factory.create(FILE))

    suspend fun installationId(): String {
        dataStore.data.first()[INSTALLATION_ID]?.let { return it }
        val created = UUID.randomUUID().toString()
        dataStore.edit { it[INSTALLATION_ID] = created }
        return created
    }

    /** 저장된 설치 id. 없으면 만들지 않고 null — 받은 푸시의 설치 id 를 대조할 때 쓴다. */
    suspend fun currentId(): String? = dataStore.data.first()[INSTALLATION_ID]

    fun observeHasId(): Flow<Boolean> = dataStore.data.map { it[INSTALLATION_ID] != null }.distinctUntilChanged()

    suspend fun tokenOwner(): String? = dataStore.data.first()[TOKEN_OWNER]

    suspend fun setTokenOwner(accountId: String) {
        dataStore.edit { it[TOKEN_OWNER] = accountId }
    }

    /** 시간대·언어를 서버에 올린 계정. */
    suspend fun profileOwner(): String? = dataStore.data.first()[PROFILE_OWNER]

    suspend fun setProfileOwner(accountId: String) {
        dataStore.edit { it[PROFILE_OWNER] = accountId }
    }

    suspend fun clear() {
        dataStore.edit { it.clear() }
    }

    private companion object {
        const val FILE = "untangle_notification_installation"
        val INSTALLATION_ID = stringPreferencesKey("installationId")
        val TOKEN_OWNER = stringPreferencesKey("tokenOwner")
        val PROFILE_OWNER = stringPreferencesKey("profileOwner")
    }
}
