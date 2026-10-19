package com.untangle.feature.chat.data.local

import android.util.Log
import com.untangle.core.cache.CacheCleaner
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import javax.inject.Inject

/** 남기면 다음 계정의 첫 턴이 사라진 `server_session_id`로 404를 받는다. */
internal class ChatHistoryCleaner @Inject constructor(private val db: ChatDatabase) : CacheCleaner {

    override suspend fun clear() {
        runCatching { withContext(Dispatchers.IO) { db.clearAllTables() } }
            .onFailure { Log.w(TAG, "chat history wipe failed", it) }
    }

    private companion object {
        const val TAG = "UntangleChat"
    }
}
