package com.untangle.feature.notice.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import kotlinx.coroutines.flow.Flow

@Dao
internal interface NoticeDao {

    @Query(
        """
        SELECT * FROM notices
        WHERE EXISTS (
            SELECT 1 FROM notice_fetch_state
            WHERE id = 0 AND session_instance_id = :sessionInstanceId
        )
        ORDER BY created_at_epoch_millis DESC
        """,
    )
    fun observeNotices(sessionInstanceId: String): Flow<List<NoticeEntity>>

    @Query(
        """
        SELECT * FROM notices
        WHERE id = :id AND EXISTS (
            SELECT 1 FROM notice_fetch_state
            WHERE notice_fetch_state.id = 0 AND session_instance_id = :sessionInstanceId
        )
        """,
    )
    fun observeNotice(id: String, sessionInstanceId: String): Flow<NoticeEntity?>

    @Query(
        """
        SELECT EXISTS(
            SELECT 1 FROM notice_fetch_state
            WHERE id = 0 AND session_instance_id = :sessionInstanceId
        )
        """,
    )
    fun observeHasFetchedNotices(sessionInstanceId: String): Flow<Boolean>

    @Query("SELECT session_instance_id FROM notice_fetch_state WHERE id = 0")
    suspend fun fetchedSessionInstanceId(): String?

    @Query("SELECT COUNT(*) FROM notices")
    suspend fun noticeCount(): Int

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
    suspend fun replaceNotices(sessionInstanceId: String, notices: List<NoticeEntity>) {
        val readIds = if (fetchedSessionInstanceId() == sessionInstanceId) readNoticeIds().toSet() else emptySet()
        deleteNotices()
        insertNotices(notices.map { it.copy(isRead = it.id in readIds) })
        markFetched(NoticeFetchStateEntity(sessionInstanceId = sessionInstanceId))
    }
}
