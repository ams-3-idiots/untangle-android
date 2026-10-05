package com.untangle.core.database.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.Upsert
import com.untangle.core.database.model.PlannedTimeRefetchRelease
import com.untangle.core.database.model.TaskEntity
import kotlinx.coroutines.flow.Flow
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import java.util.Locale

private val PLANNED_TIME_FORMAT = DateTimeFormatter.ofPattern("HH:mm", Locale.ROOT)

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
     * 그 날짜에 배정된 **남은 상위 할 일** 전부. [observeHome] 과 달리 자식 행도 완료한 행도 싣지
     * 않아, 오늘의 목록을 화면 밖(위젯)에서 읽는 소비자가 걸러 내지 않아도 된다.
     *
     * **상한을 두지 않는다** — 몇 줄을 그릴지는 소비자가 정하고, 그 소비자가 헤더에 적는 "남은
     * 개수"도 이 결과의 길이다. 상한을 두면 그 둘이 갈려 개수가 상한에서 멈춘다.
     *
     * 정렬 근거는 [observeHome] 의 active 블록과 같다(중요도 오름차순, 값이 없으면 맨 뒤 →
     * `sort_order`). 두 순서가 갈리면 같은 할 일이 두 표면에서 다른 자리에 놓인다.
     */
    @Query(
        """
        SELECT * FROM tasks
        WHERE parent_id IS NULL AND status = 'active'
          AND planned_for = :day AND deleted_at IS NULL
        ORDER BY CASE WHEN importance IS NULL THEN 4 ELSE importance END, sort_order
        """,
    )
    fun observeActiveParents(day: String): Flow<List<TaskEntity>>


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

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertIfAbsent(task: TaskEntity): Long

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

    /** 판정을 UPDATE 안에서 다시 하고 바뀐 행 수를 돌려 낡은 화면의 중복·무효 전이를 거른다. */
    @Query(
        """
        UPDATE tasks
        SET status = :to, completed_at = :completedAt, updated_at = :updatedAt
        WHERE id = :id AND parent_id IS NULL AND deleted_at IS NULL
          AND status = :from AND planned_for = :day
        """,
    )
    suspend fun setStatusOfPlannedParent(
        id: String,
        day: String,
        from: String,
        to: String,
        completedAt: String?,
        updatedAt: String,
    ): Int

    @Query(
        """
        SELECT * FROM tasks
        WHERE id = :id AND parent_id IS NULL AND deleted_at IS NULL
          AND status = :status AND planned_for = :day
        """,
    )
    suspend fun getPlannedParentForTransition(id: String, day: String, status: String): TaskEntity?

    /** 성공한 전이의 직전 행을 돌려 계측이 저장 당시 속성을 잃지 않게 한다. */
    @Transaction
    suspend fun transitionStatusOfPlannedParent(
        id: String,
        day: String,
        from: String,
        to: String,
        completedAt: String?,
        updatedAt: String,
    ): TaskEntity? {
        val before = getPlannedParentForTransition(id = id, day = day, status = from) ?: return null
        val changed = setStatusOfPlannedParent(id, day, from, to, completedAt, updatedAt)
        return before.takeIf { changed == 1 }
    }

    /**
     * 하위 작업 하나를 done 으로 쓴 **뒤에** 부른다 — 그 부모가 active 이고 살아 있는 하위가 전부 done 이면
     * 부모도 done 으로 만든다. 부모 행이 아니거나(`parent_id` 없음) 미완료 하위가 남았거나 부모가 이미
     * done/archived 면 아무 행도 바꾸지 않는다. 반환은 바뀐 행 수(0 또는 1)라 호출자가 부모 완료를 알 수
     * 있다. `completed_at` 은 [setStatus] 와 같은 이유로 여기서만 `status` 와 함께 바뀐다.
     */
    @Query(
        """
        UPDATE tasks
        SET status = 'done', completed_at = :completedAt, updated_at = :updatedAt
        WHERE id = (SELECT parent_id FROM tasks WHERE id = :subtaskId)
          AND status = 'active' AND deleted_at IS NULL
          AND NOT EXISTS (
              SELECT 1 FROM tasks s
              WHERE s.parent_id = tasks.id AND s.deleted_at IS NULL AND s.status != 'done')
        """,
    )
    suspend fun completeParentIfSubtasksDone(subtaskId: String, completedAt: String, updatedAt: String): Int

    @Query("SELECT parent_id FROM tasks WHERE id = :id")
    suspend fun parentIdOf(id: String): String?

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
     * 시작 시각도 비운다 — 날짜가 바뀌면 서버가 시각을 지우므로 기기도 같은 결과여야 한다.
     */
    @Transaction
    suspend fun restore(id: String, plannedFor: String, updatedAt: String): Int {
        val changed = reopenArchived(id, updatedAt)
        if (changed == 1) setPlannedDateTime(id, plannedFor, null, updatedAt)
        return changed
    }

    /** [restore]만 부른다 — 날짜·시각은 [setPlannedDateTime]이 쓴다. */
    @Query(
        """
        UPDATE tasks
        SET status = 'active', completed_at = NULL, updated_at = :updatedAt
        WHERE id = :id AND status = 'archived' AND deleted_at IS NULL AND parent_id IS NULL
        """,
    )
    suspend fun reopenArchived(id: String, updatedAt: String): Int

    /**
     * 사용자·AI가 `planned_for`·`planned_time`을 바꾸는 유일한 길(세 칸과 표식 해제가 한 트랜잭션).
     * 시각은 여기서만 `HH:mm`으로 바꾼다 — 서버가 초가 붙은 값을 422로 거절한다. 날짜 없이 시각만 받으면 거절한다.
     */
    @Transaction
    suspend fun setPlannedDateTime(id: String, plannedFor: String?, plannedTime: LocalTime?, updatedAt: String) {
        require(plannedFor != null || plannedTime == null) { "planned_time needs planned_for" }
        writePlannedDateTime(id, plannedFor, plannedTime?.format(PLANNED_TIME_FORMAT), updatedAt)
        releaseRefetchMark(id, PlannedTimeRefetchRelease.PLANNED_DATE_TIME_WRITE)
    }

    /** [setPlannedDateTime]만 부른다. `planned_for`를 쓰는 SET 절은 이것 하나다. */
    @Query(
        """
        UPDATE tasks SET planned_for = :plannedFor, planned_time = :plannedTime, updated_at = :updatedAt
        WHERE id = :id
        """,
    )
    suspend fun writePlannedDateTime(id: String, plannedFor: String?, plannedTime: String?, updatedAt: String)

    @Query("SELECT task_id FROM task_planned_time_refetch")
    suspend fun refetchMarkIds(): List<String>

    /** 표식을 지우는 유일한 길. [path]는 풀린 경로를 호출부가 밝히는 값이고 쓰기는 같다. */
    @Transaction
    suspend fun releaseRefetchMark(taskId: String, path: PlannedTimeRefetchRelease) {
        deleteRefetchMark(taskId)
    }

    /** [releaseRefetchMark]만 부른다. */
    @Query("DELETE FROM task_planned_time_refetch WHERE task_id = :taskId")
    suspend fun deleteRefetchMark(taskId: String)

    /**
     * 표식 행의 PATCH 응답 시각을 쓰고 표식을 푼다. `updated_at`은 올리지 않는다 — 올리면 방금 올린 행이 다시
     * 미전송이 된다. 응답을 기다리는 사이 [setPlannedDateTime]이 표식을 풀었으면 쓰지 않는다(사용자의 값이 이긴다).
     */
    @Transaction
    suspend fun applyPatchedPlannedTime(id: String, plannedTime: String?) {
        if (writePlannedTimeIfMarked(id, plannedTime) == 1) {
            releaseRefetchMark(id, PlannedTimeRefetchRelease.PATCH_RESPONSE)
        }
    }

    /** [applyPatchedPlannedTime]만 부른다. */
    @Query(
        """
        UPDATE tasks SET planned_time = :plannedTime
        WHERE id = :id AND EXISTS (SELECT 1 FROM task_planned_time_refetch WHERE task_id = :id)
        """,
    )
    suspend fun writePlannedTimeIfMarked(id: String, plannedTime: String?): Int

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

    /**
     * [since] 이후에 사용자가 직접 만든 할 일(샘플·하위 작업·삭제된 행 제외)이 있는가. `created_at`이
     * UTC ISO 밀리초라 문자열 비교가 곧 시간순이다.
     */
    @Query(
        "SELECT EXISTS(SELECT 1 FROM tasks WHERE parent_id IS NULL AND is_sample = 0 " +
            "AND deleted_at IS NULL AND created_at > :since)",
    )
    fun observeOwnTaskCreatedAfter(since: String): Flow<Boolean>

    /**
     * 서버로 아직 보내지 않은 행. 판정은 `task_sync_state` 행이 없거나 `synced_updated_at`이 지금
     * `updated_at`과 다른 것 하나뿐이다 — 기준이 둘이 되면 어느 쪽이 정본인지 정할 근거가 없다.
     *
     * soft delete 불변식(`deleted_at IS NULL` 가드)의 문서화 예외다 — 지워진 행이야말로 서버에
     * 삭제를 알려야 하므로 결과에 실려 와야 한다.
     *
     * 샘플 행(`is_sample = 1`, 하위 작업 포함, 생성·수정·삭제 모두)은 서버에 없어야 하므로 빠진다.
     *
     * 부모가 자식보다 먼저 나온다. 서버가 자식의 `parentId`로 같은 사용자의 최상위 행을 찾으므로
     * 자식을 먼저 보내면 그 요청이 거절된다.
     *
     * [limit]이 음수면 상한이 없다(SQLite `LIMIT` 의미). 올려보내기는 한 실행의 상한을 넘기고,
     * "이 행이 미전송인가"를 묻는 쪽은 상한 없이 부른다 — 같은 술어를 두 쿼리로 복제하지 않는다.
     */
    @Query(
        """
        SELECT tasks.* FROM tasks
        LEFT JOIN task_sync_state ON task_sync_state.task_id = tasks.id
        WHERE tasks.is_sample = 0
          AND (task_sync_state.task_id IS NULL
               OR task_sync_state.synced_updated_at IS NULL
               OR task_sync_state.synced_updated_at != tasks.updated_at)
        ORDER BY tasks.parent_id IS NOT NULL, tasks.created_at, tasks.id
        LIMIT :limit
        """,
    )
    suspend fun getPendingSync(limit: Int): List<TaskEntity>

    /**
     * 동기화의 ID 대조가 "서버에만 있는 id"를 가려내는 입력. soft delete 가드의 예외다 — 지워진
     * 행도 기기에 **있는** 행이라, 빠지면 그 id 를 새로 내려받아 살아 있는 행으로 되살린다.
     */
    @Query("SELECT id FROM tasks")
    suspend fun getAllIds(): List<String>

    /**
     * 서버 값을 기존 행에 반영할 때 로컬 전용 컬럼을 넘겨받으려고 읽는다. soft delete 가드의
     * 예외다 — 지워진 행에 서버가 준 값을 반영해야 할 수도 있고, [getTask]는 그 행을 null 로 준다.
     */
    @Query("SELECT * FROM tasks WHERE id = :id")
    suspend fun getTaskIncludingDeleted(id: String): TaskEntity?

    /**
     * 하드 DELETE 금지 — 유일한 예외는 [deleteAll].
     *
     * 부모와 자식을 한 문장으로 지우는 것은 화면에서 보이지 않는 것과 기기에서 지워진 것을 같게
     * 두기 위해서다 — 홈 쿼리가 부모를 통해 자식을 고르므로 부모만 지워도 화면에서는 사라지지만,
     * 서버는 자식이 지워졌다는 사실을 자식 행에서 읽는다. 하위 작업 자신을 지울 때는
     * `parent_id = :id`가 아무 행도 고르지 않아 한 행만 지워진다.
     *
     * 이미 지워진 행은 다시 스탬프하지 않는다 — 부모를 두 번 지웠을 때 먼저 지워진 자식의 삭제 시각이
     * 나중 값으로 밀리면 서버에 보낸 tombstone 과 어긋난다.
     */
    @Query(
        """
        UPDATE tasks SET deleted_at = :deletedAt, updated_at = :updatedAt
        WHERE (id = :id OR parent_id = :id) AND deleted_at IS NULL
        """,
    )
    suspend fun softDeleteWithSubtasks(id: String, deletedAt: String, updatedAt: String)

    /**
     * 계정 삭제 wipe 전용 — soft delete의 유일한 문서화 예외다. 서버 계정이 사라지면 tombstone을
     * 대조할 대상이 없고, 지워달라고 한 제목을 기기에 남기지 않는다. 행 단위 삭제는 [softDeleteWithSubtasks].
     */
    @Query("DELETE FROM tasks")
    suspend fun deleteAll()
}
