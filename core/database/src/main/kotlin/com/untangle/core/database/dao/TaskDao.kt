package com.untangle.core.database.dao

import androidx.room.Dao
import androidx.room.Query
import androidx.room.Upsert
import com.untangle.core.database.model.TaskEntity
import com.untangle.core.database.model.WidgetTaskRow
import kotlinx.coroutines.flow.Flow

/** 새 읽기 쿼리에도 `deleted_at IS NULL` 가드가 필수다(soft delete 불변식) — 예외는 [observeRemindable]. */
@Dao
interface TaskDao {

    /**
     * 홈은 이 한 스트림으로 읽는다 — 부모 active/done 이나 자식을 따로 관찰해 합치면 중간 상태가 방출된다.
     * 자식에는 status·날짜 필터가 없다: done 자식이 빠지면 n/m 이 틀어지고, [restore]는 부모만 재스탬프한다.
     * 바깥 부모 조건과 서브쿼리의 부모 조건은 항상 같아야 한다.
     */
    @Query(
        """
        SELECT * FROM tasks
        WHERE deleted_at IS NULL
          AND ((parent_id IS NULL AND status IN ('active', 'done') AND planned_for = :day)
            OR parent_id IN (SELECT id FROM tasks
                             WHERE parent_id IS NULL AND status IN ('active', 'done')
                               AND planned_for = :day AND deleted_at IS NULL))
        ORDER BY parent_id IS NOT NULL,
                 CASE WHEN parent_id IS NULL AND status = 'done' THEN 1 ELSE 0 END,
                 CASE WHEN parent_id IS NOT NULL OR status = 'done' THEN 0
                      WHEN importance IS NULL THEN 4
                      ELSE importance END,
                 sort_order
        """,
    )
    fun observeHome(day: String): Flow<List<TaskEntity>>

    /** 날짜 무관 — 보관함은 전체 기간을 담는다(홈 스트림과 달리 `planned_for` 필터가 없다). */
    @Query(
        """
        SELECT * FROM tasks
        WHERE parent_id IS NULL AND status = 'archived' AND deleted_at IS NULL
        ORDER BY sort_order
        """,
    )
    fun observeArchived(): Flow<List<TaskEntity>>

    @Query(
        """
        SELECT * FROM tasks
        WHERE parent_id = :parentId AND deleted_at IS NULL
        ORDER BY sort_order
        """,
    )
    fun observeSubtasks(parentId: String): Flow<List<TaskEntity>>

    @Query("SELECT * FROM tasks WHERE id = :id AND deleted_at IS NULL")
    suspend fun getTask(id: String): TaskEntity?

    /**
     * 홈 화면 위젯이 읽는 한 지점 — 목록과 헤더 숫자를 **한 쿼리에서** 준다. [limit] 은 읽기 상한이라
     * 목록만 자르고, `remaining_count` 는 그 상한과 무관하게 조건을 만족하는 행 전체를 센다(상한에
     * 걸린 목록의 길이를 개수로 쓰면 헤더 숫자가 그 상한에서 멈춘다).
     *
     * **바깥 WHERE 절과 서브쿼리의 WHERE 절은 한 술어를 두 번 쓴 것이라 항상 같아야 한다** — 한쪽만
     * 바뀌면 목록에 실린 행이 개수에서 빠지거나 그 반대가 되고, 그 어긋남은 화면에서만 드러난다.
     *
     * 정렬 근거는 [observeHome] 의 active 블록과 같다(중요도 오름차순, 값이 없으면 맨 뒤 →
     * `sort_order`). 두 순서가 갈리면 같은 할 일이 앱과 위젯에서 다른 자리에 놓인다.
     */
    @Query(
        """
        SELECT id, title, remind_at, (
            SELECT COUNT(*) FROM tasks
            WHERE parent_id IS NULL AND status = 'active'
              AND planned_for = :day AND deleted_at IS NULL
        ) AS remaining_count
        FROM tasks
        WHERE parent_id IS NULL AND status = 'active'
          AND planned_for = :day AND deleted_at IS NULL
        ORDER BY CASE WHEN importance IS NULL THEN 4 ELSE importance END, sort_order
        LIMIT :limit
        """,
    )
    fun observeWidgetTasks(day: String, limit: Int): Flow<List<WidgetTaskRow>>

    @Query(
        """
        SELECT MAX(planned_for) FROM tasks
        WHERE parent_id IS NULL AND planned_for < :today
          AND status != 'archived' AND deleted_at IS NULL
        """,
    )
    suspend fun lastRecordDay(today: String): String?

    @Query(
        """
        SELECT * FROM tasks
        WHERE parent_id IS NULL AND planned_for = :day
          AND status != 'archived' AND deleted_at IS NULL
        ORDER BY CASE WHEN importance IS NULL THEN 4 ELSE importance END, sort_order
        """,
    )
    suspend fun getTasksPlannedFor(day: String): List<TaskEntity>

    @Upsert
    suspend fun upsert(task: TaskEntity)

    /**
     * 형제 간 다음 `sort_order` 슬롯(1024 gap ordering). `MAX`가 soft-deleted 행을 **의도적으로
     * 포함**한다 — 비워진 슬롯을 재발급하지 않기 위해서다.
     */
    @Query(
        """
        SELECT COALESCE(MAX(sort_order), 0) + 1024 FROM tasks
        WHERE parent_id IS :parentId
        """,
    )
    suspend fun nextSortOrder(parentId: String?): Long

    /**
     * `importance`를 건드리지 않는 것은 의도적이다 — 상세 시트가 우선순위를 편집하지 않으므로
     * AI/서버가 넣은 값이 사용자 편집을 넘어 살아남는다.
     */
    @Query(
        """
        UPDATE tasks
        SET title = :title, memo = :memo,
            estimated_minutes = :estimatedMinutes,
            edited_at = :editedAt, updated_at = :updatedAt
        WHERE id = :id
        """,
    )
    suspend fun updateDetails(
        id: String,
        title: String,
        memo: String?,
        estimatedMinutes: Int?,
        editedAt: String,
        updatedAt: String,
    )

    @Query("UPDATE tasks SET title = :title, edited_at = :editedAt, updated_at = :updatedAt WHERE id = :id")
    suspend fun updateTitle(id: String, title: String, editedAt: String, updatedAt: String)

    /**
     * AI 스냅샷 반영 — `edited_at`(사용자 콘텐츠 편집 마커)을 건드리지 않아야 AI 가 덮어쓴 행과
     * 사용자가 손댄 행을 계속 구분할 수 있다.
     */
    @Query(
        """
        UPDATE tasks
        SET title = :title, memo = :memo,
            estimated_minutes = :estimatedMinutes, remind_at = :remindAt,
            sort_order = :sortOrder, updated_at = :updatedAt
        WHERE id = :id
        """,
    )
    suspend fun updateSnapshot(
        id: String,
        title: String,
        memo: String?,
        estimatedMinutes: Int?,
        remindAt: String?,
        sortOrder: Long,
        updatedAt: String,
    )

    /**
     * `completed_at` 은 `status` 와 이 한 지점에서만 함께 바뀐다 — 호출자가 빠뜨려 두 값이 어긋나지
     * 않도록 인자를 필수로 둔다.
     */
    @Query(
        """
        UPDATE tasks
        SET status = :status, completed_at = :completedAt, updated_at = :updatedAt
        WHERE id = :id
        """,
    )
    suspend fun setStatus(id: String, status: String, completedAt: String?, updatedAt: String)

    @Query(
        """
        UPDATE tasks
        SET focused_seconds = focused_seconds + :seconds, updated_at = :updatedAt
        WHERE id = :id
        """,
    )
    suspend fun addFocusedSeconds(id: String, seconds: Int, updatedAt: String)

    /**
     * 보관함 되돌리기. `planned_for`를 함께 재스탬프해야 한다 — 상태만 뒤집으면 지난 배정일에
     * 묶인 채 활성이 되어 홈(날짜 정확 일치)에도 보관함(더 이상 archived 아님)에도 없는 미아가 된다.
     * `completed_at` 도 함께 비운다 — 완료가 아닌 행에 완료 시각이 남으면 두 값이 어긋난다.
     */
    @Query(
        """
        UPDATE tasks
        SET status = 'active', planned_for = :plannedFor, completed_at = NULL, updated_at = :updatedAt
        WHERE id = :id
        """,
    )
    suspend fun restore(id: String, plannedFor: String, updatedAt: String)

    /**
     * 일괄 UPDATE는 행 신원을 남기지 않으므로, 리셋된 행을 알아야 하면 실행 **전에** 여기서 읽는다.
     *
     * **이 WHERE 절과 [archiveStaleActive]의 WHERE 절은 한 술어를 두 번 쓴 것이라 항상 같아야
     * 한다.** 한쪽만 바뀌면 보고는 됐는데 보관 안 된 행(또는 그 반대)이 생기고, 그 어긋남은 데이터로만
     * 드러나지 호출부에서 실패로 나타나지 않는다. `ORDER BY`는 이 읽기만의 것이다.
     */
    @Query(
        """
        SELECT * FROM tasks
        WHERE parent_id IS NULL AND status = 'active'
          AND planned_for < :today AND deleted_at IS NULL
        ORDER BY sort_order
        """,
    )
    suspend fun getStaleActive(today: String): List<TaskEntity>

    /** [getStaleActive]와 같은 행을 고른다 — 두 WHERE 절은 함께 고쳐라. */
    @Query(
        """
        UPDATE tasks SET status = 'archived', updated_at = :updatedAt
        WHERE parent_id IS NULL AND status = 'active'
          AND planned_for < :today AND deleted_at IS NULL
        """,
    )
    suspend fun archiveStaleActive(today: String, updatedAt: String)

    /**
     * 알림 시각을 정하는 것은 사용자 콘텐츠 편집이 아니므로 `edited_at`(AI locked 판별 마커)을
     * 건드리지 않는다.
     */
    @Query("UPDATE tasks SET remind_at = :remindAt, updated_at = :updatedAt WHERE id = :id")
    suspend fun setRemindAt(id: String, remindAt: String?, updatedAt: String)

    /**
     * soft delete 불변식(`deleted_at IS NULL` 가드)의 문서화 예외 — 삭제된 행의 알람을 취소하려면
     * 그 행이 결과에 실려 와야 한다.
     */
    @Query("SELECT * FROM tasks WHERE remind_at IS NOT NULL")
    fun observeRemindable(): Flow<List<TaskEntity>>

    /**
     * 할 일(부모 행)만 센다 — 쪼개기가 쓰는 하위 행은 사용자가 새로 적은 할 일이 아니라 한 할 일의
     * 조각이라, 함께 세면 "그날 첫 할 일"이 한 번의 쪼개기로 지나가 버린다. 삭제된 행은 포함한다
     * ("그날 앱을 썼다"는 사실은 나중에 지웠다고 사라지지 않는다).
     */
    @Query("SELECT created_at FROM tasks WHERE parent_id IS NULL")
    suspend fun getCreatedAtStamps(): List<String>

    /** 하드 DELETE 금지 — 유일한 예외는 [deleteAll]. */
    @Query("UPDATE tasks SET deleted_at = :deletedAt, updated_at = :updatedAt WHERE id = :id")
    suspend fun softDelete(id: String, deletedAt: String, updatedAt: String)

    /**
     * 계정 삭제 wipe 전용 — soft delete의 유일한 문서화 예외다. 서버 계정이 사라지면 tombstone을
     * 대조할 대상이 없고, 지워달라고 한 제목을 기기에 남기지 않는다. 행 단위 삭제는 [softDelete].
     */
    @Query("DELETE FROM tasks")
    suspend fun deleteAll()
}
