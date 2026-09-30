package com.untangle.core.database.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.Query
import com.untangle.core.database.model.FocusRecordEntity

@Dao
interface FocusRecordDao {

    @Insert
    suspend fun insert(record: FocusRecordEntity)

    @Query("SELECT * FROM focus_records WHERE task_id = :taskId ORDER BY started_at")
    suspend fun getByTask(taskId: String): List<FocusRecordEntity>

    /**
     * 아직 서버로 올리지 않은 구간. 판정은 `focus_record_upload_state` 에 짝이 있는지 하나뿐이다 —
     * 타이머의 `session_id` 로 중복을 제거하지 않는다. 한 번의 타이머 실행이 여러 구간을 만든다.
     * root 가 샘플 행인 구간은 뺀다(`tasks` 행이 없는 구간은 업로드 대상이다).
     *
     * [limit] 이 음수면 상한이 없다(SQLite `LIMIT` 의미).
     */
    @Query(
        """
        SELECT focus_records.* FROM focus_records
        LEFT JOIN focus_record_upload_state
               ON focus_record_upload_state.record_id = focus_records.id
        WHERE focus_record_upload_state.record_id IS NULL
          AND NOT EXISTS (
              SELECT 1 FROM tasks
              WHERE tasks.id = focus_records.root_task_id AND tasks.is_sample = 1
          )
        ORDER BY focus_records.created_at, focus_records.id
        LIMIT :limit
        """,
    )
    suspend fun getPendingUpload(limit: Int): List<FocusRecordEntity>

    /**
     * 앱 초기화 전용. 초기화 화면이 "할 일, 이름, 대화 기록이 모두 사라진다"고 약속하는데 구간만
     * 남으면, 초기화한 사용자가 새 계정에서 이전 계정의 계측을 만든다. 외래 키가 확인 표식도
     * 함께 지운다.
     */
    @Query("DELETE FROM focus_records")
    suspend fun deleteAll()
}
