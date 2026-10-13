package com.untangle.feature.notice.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import kotlinx.coroutines.flow.Flow

@Dao
internal interface NoticeDao {

    @Query("SELECT * FROM notices ORDER BY created_at_epoch_millis DESC")
    fun observeNotices(): Flow<List<NoticeEntity>>

    @Query("SELECT * FROM notices WHERE id = :id")
    fun observeNotice(id: String): Flow<NoticeEntity?>

    @Query("SELECT EXISTS(SELECT 1 FROM notice_fetch_state WHERE id = 0)")
    fun observeHasFetchedNotices(): Flow<Boolean>

    @Query("SELECT * FROM notice_fetch_state WHERE id = 0")
    fun observeFetchState(): Flow<NoticeFetchStateEntity?>

    @Query("SELECT account_id FROM notice_fetch_state WHERE id = 0")
    suspend fun fetchedAccountId(): String?

    @Query("UPDATE notices SET is_read = 1 WHERE id = :id AND is_read = 0")
    suspend fun markRead(id: String)

    @Query("SELECT id FROM notices WHERE is_read = 1")
    suspend fun readNoticeIds(): List<String>

    @Query("DELETE FROM notices")
    suspend fun deleteNotices()

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertNotices(notices: List<NoticeEntity>)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun markFetched(state: NoticeFetchStateEntity)

    @Transaction
    suspend fun replaceNotices(accountId: String, notices: List<NoticeEntity>) {
        val readIds = if (fetchedAccountId() == accountId) readNoticeIds().toSet() else emptySet()
        deleteNotices()
        insertNotices(notices.map { it.copy(isRead = it.id in readIds) })
        markFetched(NoticeFetchStateEntity(accountId = accountId))
    }
}
