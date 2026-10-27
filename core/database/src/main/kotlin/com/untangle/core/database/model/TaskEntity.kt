package com.untangle.core.database.model

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

/**
 * 컬럼 계약(이름·타입·nullability)은 모바일 공동 확정 DDL과 1:1이며 플랫폼별로 갈라지면 안 된다.
 * 인덱스·FK는 플랫폼 로컬 추가. CHECK 제약은 Room이 표현하지 못하므로 유효값 강제는 소비 피처의
 * ACL/UseCase 소관이다.
 */
@Entity(
    tableName = "tasks",
    foreignKeys = [
        ForeignKey(
            entity = TaskEntity::class,
            parentColumns = ["id"],
            childColumns = ["parent_id"],
            // Default NO_ACTION: soft-delete 체계라 부모는 하드 삭제되지 않는다는 전제.
        ),
    ],
    indices = [
        // 모든 목록 조회가 parent_id(IS NULL 또는 = ?)로 먼저 거른다. status는 값이 셋뿐이라 인덱스가 거르지 못한다.
        Index(value = ["parent_id", "sort_order"]),
        Index(value = ["parent_id", "planned_for"]),
    ],
)
data class TaskEntity(
    @PrimaryKey
    val id: String,
    val title: String,
    val memo: String? = null,
    /** 1(높음) | 2(중간) | 3(낮음); null = 미지정. */
    val importance: Int? = null,
    @ColumnInfo(name = "estimated_minutes")
    val estimatedMinutes: Int? = null,
    /** 로컬 벽시계 날짜 `'YYYY-MM-DD'`. */
    @ColumnInfo(name = "due_date")
    val dueDate: String? = null,
    /** 로컬 시각 `'HH:MM'` — [dueDate]가 있을 때만 의미가 있다. */
    @ColumnInfo(name = "due_time")
    val dueTime: String? = null,
    /** 알림 리드타임 분 (10|30|60|180|1440); null = 알림 없음. */
    @ColumnInfo(name = "reminder_minutes_before")
    val reminderMinutesBefore: Int? = null,
    /**
     * 배정된 논리적 날짜 `'YYYY-MM-DD'`(로컬 벽시계), null 이면 날짜 없는 할 일로 할 일 탭만 읽는다.
     * **마감일 [dueDate]와는 다른 축**이다([dueTime]·리마인더는 마감 축에 매달린다). `=`·`<` 비교는 null 행을
     * 말없이 빼므로 날짜 없는 할 일을 넣을 조회는 `planned_for IS NULL` 을 따로 적는다.
     */
    @ColumnInfo(name = "planned_for")
    val plannedFor: String? = null,
    @ColumnInfo(name = "source_excerpt")
    val sourceExcerpt: String? = null,
    /** canonical **소문자** 'active' | 'done' | 'archived'. */
    @ColumnInfo(defaultValue = "active")
    val status: String = "active",
    /** 하위작업의 부모 [id] — 1단계까지만. */
    @ColumnInfo(name = "parent_id")
    val parentId: String? = null,
    /** 형제 간 실행 순서, 1024 gap 할당(`TaskDao.nextSortOrder`). */
    @ColumnInfo(name = "sort_order")
    val sortOrder: Long,
    @ColumnInfo(name = "source_session_id")
    val sourceSessionId: String? = null,
    /** 마지막 **사용자 콘텐츠 편집** 시각 = AI locked 판별 마커. 상태 전환은 이 값을 건드리지 않는다. */
    @ColumnInfo(name = "edited_at")
    val editedAt: String? = null,
    /** UTC ISO-8601 밀리초 `YYYY-MM-DDTHH:mm:ss.SSS'Z'` — 사전순=시간순이 정렬의 전제다. */
    @ColumnInfo(name = "created_at")
    val createdAt: String,
    /** 모든 종류의 쓰기가 갱신한다. */
    @ColumnInfo(name = "updated_at")
    val updatedAt: String,
    /** soft delete 시각; null = 살아 있는 행. 하드 DELETE 금지. */
    @ColumnInfo(name = "deleted_at")
    val deletedAt: String? = null,
    /**
     * 사용자가 정한 알림 시각(UTC ISO-8601 밀리초, [createdAt]과 같은 포맷); null = 알림 없음.
     * 마감 축([dueDate]·[dueTime]·[reminderMinutesBefore])과 무관한 별개 축이다.
     */
    @ColumnInfo(name = "remind_at")
    val remindAt: String? = null,
    /** 이 행에 누적된 집중 초. `focus_records` 구간 합의 사본이며, 어긋나면 그쪽이 정본이다. */
    @ColumnInfo(name = "focused_seconds", defaultValue = "0")
    val focusedSeconds: Int = 0,
    /** 완료로 바뀐 시각([createdAt]과 같은 포맷); null = 완료 상태가 아니다. */
    @ColumnInfo(name = "completed_at")
    val completedAt: String? = null,
    /** 설명용 샘플 행 표식 — 서버로 나가지 않는 로컬 전용 값이다. */
    @ColumnInfo(name = "is_sample", defaultValue = "0")
    val isSample: Boolean = false,
    /**
     * [plannedFor] 날짜 위의 벽시계 시작 시각 `'HH:mm'`; null = 시각 없음이고 [plannedFor]가 null이면 항상 null.
     * 사용자·AI의 쓰기는 `TaskDao.setPlannedDateTime` 하나다(서버 값 반영은 제외).
     */
    @ColumnInfo(name = "planned_time")
    val plannedTime: String? = null,
)
