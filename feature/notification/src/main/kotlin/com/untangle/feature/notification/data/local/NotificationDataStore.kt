package com.untangle.feature.notification.data.local

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import com.untangle.core.datastore.PreferencesStoreFactory
import kotlinx.coroutines.flow.first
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

    suspend fun tokenOwner(): String? = dataStore.data.first()[TOKEN_OWNER]

    suspend fun setTokenOwner(accountId: String) {
        dataStore.edit { it[TOKEN_OWNER] = accountId }
    }

    suspend fun clear() {
        dataStore.edit { it.clear() }
    }

    private companion object {
        const val FILE = "untangle_notification_installation"
        val INSTALLATION_ID = stringPreferencesKey("installationId")
        val TOKEN_OWNER = stringPreferencesKey("tokenOwner")
    }
}
