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
            // 일정 사본과 캘린더 연결은 계정 수명이다. 맞춘 상태 행을 함께 지워야 사본 올리기가 빈 표를 맞춘 것으로 읽지 않는다.
            database.eventDao().deleteAllEvents()
            database.eventDao().deleteSyncState()
            database.eventDao().deleteCalendarLink()
        }
    }
}
