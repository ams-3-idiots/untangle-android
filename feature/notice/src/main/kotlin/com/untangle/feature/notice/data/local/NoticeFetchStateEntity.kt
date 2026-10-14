package com.untangle.feature.notice.data.local

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "notice_fetch_state")
internal data class NoticeFetchStateEntity(
    @PrimaryKey val id: Int = SINGLETON_ID,
) {
    private companion object {
        const val SINGLETON_ID = 0
    }
}
