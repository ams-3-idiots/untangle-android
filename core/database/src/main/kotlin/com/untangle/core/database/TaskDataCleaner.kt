package com.untangle.core.database

import androidx.room.withTransaction
import com.untangle.core.cache.CacheCleaner

internal class TaskDataCleaner(private val database: UntangleDatabase) : CacheCleaner {

    override suspend fun clear() {
        database.withTransaction {
            database.taskDao().deleteAll()
            database.focusRecordDao().deleteAll()
            // 다음 계정의 설치가 앞 계정의 미전송 이벤트를 채택하지 않게 한다.
            database.engagementDao().resetQueue()
        }
    }
}
