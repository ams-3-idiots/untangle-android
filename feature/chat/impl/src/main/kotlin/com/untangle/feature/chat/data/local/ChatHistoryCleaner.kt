package com.untangle.feature.chat.data.local

import com.untangle.core.cache.CacheCleaner
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import javax.inject.Inject

/** 남기면 다음 계정의 첫 턴이 사라진 `server_session_id`로 404를 받는다. */
internal class ChatHistoryCleaner @Inject constructor(private val db: ChatDatabase) : CacheCleaner {

    override suspend fun clear() {
        withContext(Dispatchers.IO) { db.clearAllTables() }
    }
}
