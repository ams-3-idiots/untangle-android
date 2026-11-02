package com.untangle.core.database.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.Upsert
import com.untangle.core.database.model.PlanDayRow
import com.untangle.core.database.model.TaskCompletionState
import com.untangle.core.database.model.TaskEntity
import com.untangle.core.database.model.engagementProperties
import kotlinx.coroutines.flow.Flow

/**
 * 새 읽기 쿼리에도 `deleted_at IS NULL` 가드가 필수다(soft delete 불변식). 지워진 행을 일부러 읽는 예외는
 * [nextSortOrder]·[parentIdOf]·[observeRemindable]·[getCreatedAtStamps]·[getPendingSync]·[observeHasPendingSync]·
 * [getAllIds]·[getTaskIncludingDeleted]·[completionStateOf]뿐이고, 각자의 이유는 그 KDoc에 있다.
 */
@Dao
abstract class TaskDao {

    /**
     * 할 일 탭은 이 한 스트림으로 읽는다 — 부모 active/done 이나 자식을 따로 관찰해 합치면 중간 상태가 방출된다.
     * 부모는 날짜 없는 행만이고, done 은 [doneSince](`completed_at` 과 같은 UTC ISO 밀리초라 문자열 비교가 곧
     * 시간 비교) 이후 완료한 것만이다. 상한을 두지 않아 구독 중 자정을 넘긴 뒤 완료한 행도 그 자리에 남는다.
     * `completed_at` 이 빈 done 은 비교가 거짓이라 빠진다.
     * 자식에는 status·날짜 필터가 없다: done 자식이 빠지면 n/m 이 틀어지고, 자식의 `planned_for` 는 부모와 다를 수 있다.
     * 바깥 부모 조건과 서브쿼리의 부모 조건은 항상 같아야 한다.
     */
    @Query(
        """
        SELECT * FROM tasks
        WHERE deleted_at IS NULL
          AND ((parent_id IS NULL AND planned_for IS NULL
                AND (status = 'active' OR (status = 'done' AND completed_at >= :doneSince)))
            OR parent_id IN (SELECT id FROM tasks
                             WHERE parent_id IS NULL AND planned_for IS NULL
                               AND (status = 'active' OR (status = 'done' AND completed_at >= :doneSince))
                               AND deleted_at IS NULL))
        ORDER BY parent_id IS NOT NULL,
                 CASE WHEN parent_id IS NULL AND status = 'done' THEN 1 ELSE 0 END,
                 sort_order
        """,
    )
    abstract fun observeInbox(doneSince: String): Flow<List<TaskEntity>>

    /**
     * [observeInbox]과 같은 한 스트림 구조로 [day] 와, 자정을 넘는 블록용 전날에 배정된 행을 읽는다.
     * 바깥 부모 조건과 서브쿼리의 부모 조건은 항상 같아야 하고, 자식에는 status·날짜 필터가 없다.
     * 전날 행이 자정을 넘어 [day] 로 이어지는지는 이 쿼리가 가르지 않고 소비자(placeBlocks)가 거른다.
     */
    @Query(
        """
        SELECT tasks.*, d.dropped_at FROM tasks
        LEFT JOIN task_drop_state d ON d.task_id = tasks.id
        WHERE tasks.deleted_at IS NULL
          AND ((tasks.parent_id IS NULL AND tasks.status IN ('active', 'done')
                AND tasks.planned_for IN (:day, date(:day, '-1 day')))
            OR tasks.parent_id IN (SELECT id FROM tasks
                                   WHERE parent_id IS NULL AND status IN ('active', 'done')
                                     AND planned_for IN (:day, date(:day, '-1 day'))
                                     AND deleted_at IS NULL))
        ORDER BY tasks.created_at, tasks.id
        """,
    )
    abstract fun observePlanDay(day: String): Flow<List<PlanDayRow>>

    /** 완료만 있는 날도 점이라 status 조건은 [observeInbox] 의 부모 조건과 같다. */
    @Query(
        """
        SELECT DISTINCT planned_for FROM tasks
        WHERE parent_id IS NULL AND status IN ('active', 'done') AND deleted_at IS NULL
          AND planned_for BETWEEN :from AND :to
        ORDER BY planned_for
        """,
    )
    abstract fun observeDaysWithParents(from: String, to: String): Flow<List<String>>

    @Query(
        """
        SELECT * FROM tasks
        WHERE parent_id = :parentId AND deleted_at IS NULL
        ORDER BY sort_order
        """,
    )
    abstract fun observeSubtasks(parentId: String): Flow<List<TaskEntity>>

    @Query("SELECT * FROM tasks WHERE id = :id AND deleted_at IS NULL")
    abstract suspend fun getTask(id: String): TaskEntity?

    @Query("SELECT id FROM tasks WHERE id IN (:ids) AND status = 'active' AND deleted_at IS NULL")
    abstract fun observeActiveIdsAmong(ids: List<String>): Flow<List<String>>

    /** 상태와 관계없이 지워지지 않은 행 전부 — 찾지 못한 id는 결과에 없다. */
    @Query("SELECT * FROM tasks WHERE id IN (:ids) AND deleted_at IS NULL")
    abstract fun observeTasksAmong(ids: List<String>): Flow<List<TaskEntity>>

    /**
     * 그 날짜에 배정된 **남은 상위 할 일** 전부. [observeInbox] 과 달리 자식 행도 완료한 행도 싣지
     * 않아, 오늘의 목록을 화면 밖(위젯)에서 읽는 소비자가 걸러 내지 않아도 된다.
     *
     * **상한을 두지 않는다** — 몇 줄을 그릴지는 소비자가 정하고, 그 소비자가 헤더에 적는 "남은
     * 개수"도 이 결과의 길이다. 상한을 두면 그 둘이 갈려 개수가 상한에서 멈춘다.
     *
     * 시작 시각 오름차순이고 시각 없는 행은 맨 뒤다(`HH:mm` 이라 사전순 = 시간순). 같은 시각끼리는
     * [observeInbox] 의 active 블록과 같은 근거(`sort_order`)로 가른다.
     */
    @Query(
        """
        SELECT * FROM tasks
        WHERE parent_id IS NULL AND status = 'active'
          AND planned_for = :day AND deleted_at IS NULL
        ORDER BY planned_time IS NULL, planned_time, sort_order
        """,
    )
    abstract fun observeActiveParents(day: String): Flow<List<TaskEntity>>

    /**
     * 날짜 없는 **남은 상위 할 일**에서 샘플을 뺀 전부(보관함 위젯). [observeInbox] 의 active 블록과
     * 같은 순서이고, [observeActiveParents] 와 같은 이유로 상한을 두지 않는다.
     */
    @Query(
        """
        SELECT * FROM tasks
        WHERE parent_id IS NULL AND status = 'active'
          AND planned_for IS NULL AND deleted_at IS NULL AND is_sample = 0
        ORDER BY sort_order
        """,
    )
    abstract fun observeActiveUndatedParents(): Flow<List<TaskEntity>>

    @Upsert
    abstract suspend fun upsert(task: TaskEntity)

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    abstract suspend fun insertIfAbsent(task: TaskEntity): Long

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
    abstract suspend fun nextSortOrder(parentId: String?): Long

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
    abstract suspend fun updateDetails(
        id: String,
        title: String,
        memo: String?,
        estimatedMinutes: Int?,
        editedAt: String,
        updatedAt: String,
    )

    @Query("UPDATE tasks SET title = :title, edited_at = :editedAt, updated_at = :updatedAt WHERE id = :id")
    abstract suspend fun updateTitle(id: String, title: String, editedAt: String, updatedAt: String)

    /**
     * AI 스냅샷 반영 — `edited_at`(사용자 콘텐츠 편집 마커)을 건드리지 않아야 AI 가 덮어쓴 행과
     * 사용자가 손댄 행을 계속 구분할 수 있다. 기존 행의 `sort_order`도 쓰지 않아 고친 할 일이 목록에서
     * 자리를 옮기지 않는다.
     */
    @Query(
        """
        UPDATE tasks
        SET title = :title, memo = :memo,
            estimated_minutes = :estimatedMinutes, remind_at = :remindAt,
            updated_at = :updatedAt
        WHERE id = :id
        """,
    )
    abstract suspend fun updateSnapshot(
        id: String,
        title: String,
        memo: String?,
        estimatedMinutes: Int?,
        remindAt: String?,
        updatedAt: String,
    )

    /**
     * `completed_at` 은 `status` 와 이 한 지점에서만 함께 바뀐다 — 호출자가 빠뜨려 두 값이 어긋나지
     * 않도록 인자를 필수로 둔다. 완료 쓰기는 이벤트를 함께 남기는 public 래퍼로만 연다.
     */
    @Query(
        """
        UPDATE tasks
        SET status = :status, completed_at = :completedAt, updated_at = :updatedAt
        WHERE id = :id
        """,
    )
    internal abstract suspend fun setStatus(id: String, status: String, completedAt: String?, updatedAt: String)

    /**
     * 사용자가 고른 행의 상태를 쓰고, done 에 들고 나는 전이면 `task_completion_changed`(direct)를 같은
     * 트랜잭션에 남긴다. 이벤트마다 [newEventId]를 한 번 부른다.
     */
    @Transaction
    open suspend fun updateStatus(
        id: String,
        status: String,
        completedAt: String?,
        updatedAt: String,
        newEventId: () -> String,
    ) {
        val before = completionStateOf(id)
        setStatus(id, status, completedAt, updatedAt)
        if (before != null && (before.status == STATUS_DONE) != (status == STATUS_DONE)) {
            recordCompletionChange(id, checked = status == STATUS_DONE, direct = true, updatedAt, newEventId())
        }
    }

    /**
     * [updateStatus] 뒤 done 이면 [completeParentIfSubtasksDone]을 같은 스탬프로 잇는다. 연쇄 완료한 부모는
     * direct = false 로 남기고, 반환은 부모가 연쇄 완료됐는지다.
     */
    @Transaction
    open suspend fun updateStatusAndCompleteParent(
        id: String,
        status: String,
        completedAt: String?,
        updatedAt: String,
        newEventId: () -> String,
    ): Boolean {
        updateStatus(id, status, completedAt, updatedAt, newEventId)
        if (status != STATUS_DONE || completedAt == null) return false
        if (completeParentIfSubtasksDone(id, completedAt, updatedAt) == 0) return false
        val parentId = checkNotNull(parentIdOf(id))
        recordCompletionChange(parentId, checked = true, direct = false, updatedAt, newEventId())
        return true
    }

    /** [setStatus]가 가드 없이 쓰므로 같은 행을 읽는다. */
    @Query(
        """
        SELECT t.status AS status, t.is_sample AS is_sample,
               CASE WHEN t.parent_id IS NULL THEN t.planned_for ELSE p.planned_for END AS planned_for
        FROM tasks t LEFT JOIN tasks p ON p.id = t.parent_id
        WHERE t.id = :id
        """,
    )
    internal abstract suspend fun completionStateOf(id: String): TaskCompletionState?

    @Query("INSERT OR IGNORE INTO engagement_cursor (id, next_sequence) VALUES (0, 1)")
    internal abstract suspend fun ensureEngagementCursor()

    @Query(
        """
        INSERT INTO engagement_events (event_id, installation_id, sequence, type, occurred_at, properties)
        SELECT :eventId, installation_id, next_sequence, :type, :occurredAt, :properties
        FROM engagement_cursor WHERE id = 0
        """,
    )
    internal abstract suspend fun insertEngagementEvent(eventId: String, type: String, occurredAt: String, properties: String)

    @Query("UPDATE engagement_cursor SET next_sequence = next_sequence + 1 WHERE id = 0")
    internal abstract suspend fun advanceEngagementSequence()

    /** 판정을 UPDATE 안에서 다시 하고 바뀐 행 수를 돌려 낡은 화면의 중복·무효 전이를 거른다. */
    @Query(
        """
        UPDATE tasks
        SET status = :to, completed_at = :completedAt, updated_at = :updatedAt
        WHERE id = :id AND parent_id IS NULL AND deleted_at IS NULL
          AND status = :from AND planned_for = :day
        """,
    )
    internal abstract suspend fun setStatusOfPlannedParent(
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
    internal abstract suspend fun getPlannedParentForTransition(id: String, day: String, status: String): TaskEntity?

    /** 성공한 전이의 직전 행을 돌려 계측이 저장 당시 속성을 잃지 않게 한다. 완료 이벤트는 [updateStatus]와 같다. */
    @Transaction
    open suspend fun transitionStatusOfPlannedParent(
        id: String,
        day: String,
        from: String,
        to: String,
        completedAt: String?,
        updatedAt: String,
        newEventId: () -> String,
    ): TaskEntity? {
        val before = getPlannedParentForTransition(id = id, day = day, status = from) ?: return null
        if (setStatusOfPlannedParent(id, day, from, to, completedAt, updatedAt) != 1) return null
        if ((from == STATUS_DONE) != (to == STATUS_DONE)) {
            recordCompletionChange(id, checked = to == STATUS_DONE, direct = true, updatedAt, newEventId())
        }
        return before
    }

    /** [setStatusOfPlannedParent] 와 같이 판정을 UPDATE 안에서 다시 한다. 하위 할 일은 건드리지 않는다. */
    @Query(
        """
        UPDATE tasks
        SET status = 'done', completed_at = :completedAt, updated_at = :updatedAt
        WHERE id = :id AND parent_id IS NULL AND deleted_at IS NULL
          AND status = 'active' AND planned_for IS NULL
        """,
    )
    internal abstract suspend fun setUndatedParentDone(id: String, completedAt: String, updatedAt: String): Int

    @Query(
        """
        SELECT * FROM tasks
        WHERE id = :id AND parent_id IS NULL AND deleted_at IS NULL
          AND status = 'active' AND planned_for IS NULL
        """,
    )
    internal abstract suspend fun getUndatedParentForCompletion(id: String): TaskEntity?

    /** 날짜 없는 active 상위 할 일만 done 으로 바꾸고, 바뀌었을 때만 직전 행을 돌려준다. */
    @Transaction
    open suspend fun completeUndatedParent(
        id: String,
        completedAt: String,
        updatedAt: String,
        newEventId: () -> String,
    ): TaskEntity? {
        val before = getUndatedParentForCompletion(id) ?: return null
        if (setUndatedParentDone(id, completedAt, updatedAt) != 1) return null
        recordCompletionChange(id, checked = true, direct = true, updatedAt, newEventId())
        return before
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
    internal abstract suspend fun completeParentIfSubtasksDone(subtaskId: String, completedAt: String, updatedAt: String): Int

    /**
     * soft delete 가드의 예외다 — [completeParentIfSubtasksDone]의 서브쿼리와 같은 행을 골라야 한다. 한쪽에만
     * 가드를 걸면 부모는 완료됐는데 그 부모 id가 null로 나온다.
     */
    @Query("SELECT parent_id FROM tasks WHERE id = :id")
    abstract suspend fun parentIdOf(id: String): String?

    @Query(
        """
        UPDATE tasks
        SET focused_seconds = focused_seconds + :seconds, updated_at = :updatedAt
        WHERE id = :id
        """,
    )
    abstract suspend fun addFocusedSeconds(id: String, seconds: Int, updatedAt: String)

    /**
     * 사용자·AI가 `planned_for`·`planned_time`을 바꾸는 유일한 길(세 칸을 한 문장으로 쓴다).
     * 시각은 `HH:mm` 문자열로 받는다. 날짜 없이 시각만 받으면 거절한다.
     */
    suspend fun setPlannedDateTime(id: String, plannedFor: String?, plannedTime: String?, updatedAt: String) {
        require(plannedFor != null || plannedTime == null) { "planned_time needs planned_for" }
        writePlannedDateTime(id, plannedFor, plannedTime, updatedAt)
    }

    /** [setPlannedDateTime]만 부른다. DAO 안에서 `planned_for`를 쓰는 SET 절은 이것 하나다(11→12 알림·오늘 할 일 이관은 마이그레이션 SQL). */
    @Query(
        """
        UPDATE tasks SET planned_for = :plannedFor, planned_time = :plannedTime, updated_at = :updatedAt
        WHERE id = :id
        """,
    )
    abstract suspend fun writePlannedDateTime(id: String, plannedFor: String?, plannedTime: String?, updatedAt: String)

    /**
     * 알림 시각을 정하는 것은 사용자 콘텐츠 편집이 아니므로 `edited_at`(AI locked 판별 마커)을
     * 건드리지 않는다.
     */
    @Query("UPDATE tasks SET remind_at = :remindAt, updated_at = :updatedAt WHERE id = :id")
    abstract suspend fun setRemindAt(id: String, remindAt: String?, updatedAt: String)

    @Query("UPDATE tasks SET sort_order = :sortOrder, updated_at = :updatedAt WHERE id = :id")
    abstract suspend fun setSortOrder(id: String, sortOrder: Long, updatedAt: String)

    /**
     * 형제 [ids]를 이 순서로 늘어놓는다. 새 슬롯을 발급하지 않고 그 행들이 가진 `sort_order`를 작은 값부터 다시
     * 나눠 준다 — [ids]에 없는 형제(날짜가 있는 할 일 등)와의 앞뒤가 그대로이고, 자리가 바뀐 행만 쓴다.
     * 두 기기가 따로 발급해 값이 같은 슬롯은 1씩 벌려 순서가 생기게 한다.
     */
    @Transaction
    open suspend fun reorder(ids: List<String>, updatedAt: String) {
        val rows = ids.mapNotNull { getTask(it) }
        val slots = rows.map(TaskEntity::sortOrder).sorted().runningReduce { prev, slot -> maxOf(slot, prev + 1) }
        slots.zip(rows).forEach { (sortOrder, row) ->
            if (row.sortOrder != sortOrder) setSortOrder(row.id, sortOrder, updatedAt)
        }
    }

    /** 값이 그대로일 때 부르면 `edited_at`이 찍힌다. 호출자는 바뀔 때만 부른다. */
    @Query(
        """
        UPDATE tasks SET estimated_minutes = :estimatedMinutes, edited_at = :editedAt, updated_at = :updatedAt
        WHERE id = :id
        """,
    )
    abstract suspend fun setEstimatedMinutes(id: String, estimatedMinutes: Int?, editedAt: String, updatedAt: String)

    /** `ON CONFLICT DO UPDATE`는 minSdk 28 SQLite가 지원하지 않아 `INSERT OR REPLACE`로 쓴다. */
    @Query("INSERT OR REPLACE INTO task_drop_state (task_id, dropped_at) VALUES (:id, :droppedAt)")
    abstract suspend fun setDroppedAt(id: String, droppedAt: String)

    @Query("DELETE FROM task_drop_state WHERE task_id = :id")
    abstract suspend fun clearDroppedAt(id: String)

    @Query("SELECT dropped_at FROM task_drop_state WHERE task_id = :id")
    abstract suspend fun getDroppedAt(id: String): String?

    /**
     * soft delete 불변식(`deleted_at IS NULL` 가드)의 문서화 예외 — 삭제된 행의 알람을 취소하려면
     * 그 행이 결과에 실려 와야 한다.
     */
    @Query("SELECT * FROM tasks WHERE remind_at IS NOT NULL")
    abstract fun observeRemindable(): Flow<List<TaskEntity>>

    /**
     * 할 일(부모 행)만 센다 — 쪼개기가 쓰는 하위 행은 사용자가 새로 적은 할 일이 아니라 한 할 일의
     * 조각이라, 함께 세면 "그날 첫 할 일"이 한 번의 쪼개기로 지나가 버린다. 삭제된 행은 포함한다
     * ("그날 앱을 썼다"는 사실은 나중에 지웠다고 사라지지 않는다).
     */
    @Query("SELECT created_at FROM tasks WHERE parent_id IS NULL")
    abstract suspend fun getCreatedAtStamps(): List<String>

    /** 부모와 하위 할 일을 함께 읽는다. 완료를 되돌린 행은 `completed_at`이 비어 빠진다. */
    @Query("SELECT completed_at FROM tasks WHERE completed_at IS NOT NULL AND is_sample = 0 AND deleted_at IS NULL")
    abstract suspend fun getCompletedAtStamps(): List<String>

    /**
     * [since] 이후에 사용자가 직접 만든 할 일(샘플·하위 작업·삭제된 행 제외)이 있는가. `created_at`이
     * UTC ISO 밀리초라 문자열 비교가 곧 시간순이다.
     */
    @Query(
        "SELECT EXISTS(SELECT 1 FROM tasks WHERE parent_id IS NULL AND is_sample = 0 " +
            "AND deleted_at IS NULL AND created_at > :since)",
    )
    abstract fun observeOwnTaskCreatedAfter(since: String): Flow<Boolean>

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
    abstract suspend fun getPendingSync(limit: Int): List<TaskEntity>

    /** [getPendingSync]가 행을 하나라도 낼 때 true. WHERE 절은 그 쿼리와 글자 그대로 같아야 한다. */
    @Query(
        """
        SELECT EXISTS(
            SELECT 1 FROM tasks
            LEFT JOIN task_sync_state ON task_sync_state.task_id = tasks.id
            WHERE tasks.is_sample = 0
              AND (task_sync_state.task_id IS NULL
                   OR task_sync_state.synced_updated_at IS NULL
                   OR task_sync_state.synced_updated_at != tasks.updated_at))
        """,
    )
    abstract fun observeHasPendingSync(): Flow<Boolean>

    /**
     * 동기화의 ID 대조가 "서버에만 있는 id"를 가려내는 입력. soft delete 가드의 예외다 — 지워진
     * 행도 기기에 **있는** 행이라, 빠지면 그 id 를 새로 내려받아 살아 있는 행으로 되살린다.
     */
    @Query("SELECT id FROM tasks")
    abstract suspend fun getAllIds(): List<String>

    /**
     * 서버 값을 기존 행에 반영할 때 로컬 전용 컬럼을 넘겨받으려고 읽는다. soft delete 가드의
     * 예외다 — 지워진 행에 서버가 준 값을 반영해야 할 수도 있고, [getTask]는 그 행을 null 로 준다.
     */
    @Query("SELECT * FROM tasks WHERE id = :id")
    abstract suspend fun getTaskIncludingDeleted(id: String): TaskEntity?

    /**
     * `tasks` 행의 하드 DELETE 금지 — 유일한 예외는 [deleteAll].
     *
     * 부모와 자식을 한 문장으로 지우는 것은 화면에서 보이지 않는 것과 기기에서 지워진 것을 같게
     * 두기 위해서다 — Inbox 쿼리가 부모를 통해 자식을 고르므로 부모만 지워도 화면에서는 사라지지만,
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
    abstract suspend fun softDeleteWithSubtasks(id: String, deletedAt: String, updatedAt: String)

    /**
     * [ids] 중 active 부모의 active 하위 작업만 지운다. 큰 할 일은 지우지 않고, 부모가 완료·보관·삭제된
     * 하위 작업과 이미 지워진 행(원래 `deleted_at` 유지)은 건드리지 않는다.
     */
    @Query(
        """
        UPDATE tasks SET deleted_at = :deletedAt, updated_at = :updatedAt
        WHERE id IN (:ids) AND parent_id IS NOT NULL AND status = 'active' AND deleted_at IS NULL
          AND parent_id IN (SELECT id FROM tasks WHERE status = 'active' AND deleted_at IS NULL)
        """,
    )
    abstract suspend fun softDeleteActiveSubtasks(ids: List<String>, deletedAt: String, updatedAt: String)

    /**
     * [softDeleteWithSubtasks]를 되돌린다 — `deleted_at`이 [deletedAt]과 같은 행만 되살리므로 그 삭제보다
     * 먼저 따로 지운 자식은 지운 채 남는다. `edited_at`은 건드리지 않는다.
     */
    @Query(
        """
        UPDATE tasks SET deleted_at = NULL, updated_at = :updatedAt
        WHERE (id = :id OR parent_id = :id) AND deleted_at = :deletedAt
        """,
    )
    abstract suspend fun restoreSoftDeleted(id: String, deletedAt: String, updatedAt: String)

    /**
     * 세션 폐기의 삭제(`TaskDataCleaner`) 전용 — soft delete의 유일한 문서화 예외다. 세션이 사라지면
     * tombstone을 대조할 계정이 없고, 다음 계정에 이전 계정의 제목을 남기지 않는다. 행 단위 삭제는 [softDeleteWithSubtasks].
     */
    @Query("DELETE FROM tasks")
    abstract suspend fun deleteAll()
}

private const val STATUS_DONE = "done"

private suspend fun TaskDao.recordCompletionChange(
    id: String,
    checked: Boolean,
    direct: Boolean,
    occurredAt: String,
    eventId: String,
) {
    val state = checkNotNull(completionStateOf(id))
    ensureEngagementCursor()
    insertEngagementEvent(
        eventId = eventId,
        type = "task_completion_changed",
        occurredAt = occurredAt,
        properties = engagementProperties(
            "taskId" to id,
            "plannedFor" to state.plannedFor,
            "isSample" to state.isSample,
            "checked" to checked,
            "direct" to direct,
        ),
    )
    advanceEngagementSequence()
}
