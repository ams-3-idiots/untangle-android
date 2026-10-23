package com.untangle.feature.chat.data.local

import com.untangle.core.cache.CacheCleaner
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import javax.inject.Inject

/**
 * 남기면 다음 계정의 첫 턴이 사라진 `server_session_id`로 404를 받는다. 탱글 동기화 기록도 함께 비운다 —
 * 남기면 다음 계정의 항목이 이전 계정의 기준 시각에 걸려 탱글에 실리지 않는다.
 */
internal class ChatHistoryCleaner @Inject constructor(
    private val db: ChatDatabase,
    private val tangleSyncStore: TangleSyncStore,
) : CacheCleaner {

    override suspend fun clear() {
        withContext(Dispatchers.IO) {
            db.clearAllTables()
            tangleSyncStore.clear()
        }
    }
}
