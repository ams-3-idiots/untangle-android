package com.untangle.core.database.model

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.PrimaryKey

/**
 * 서버로 올라간 것이 확인된 집중 구간. 짝이 **없는** [FocusRecordEntity] 가 업로드 대상이다.
 *
 * `focus_records` 의 컬럼 계약도 iOS 와 1:1 인 공동 DDL 이라 업로드 상태를 거기 넣지 않는다 —
 * 서버 계약이 그 값을 플랫폼 내부 구현으로 넘겼다. `task_sync_state` 와 같은 모양이라 읽는 사람이
 * 두 번째 형태를 배우지 않아도 된다.
 *
 * FK 가 `CASCADE` 인 것은 표식의 수명을 구간 행에 묶기 위해서다 — 초기화가 구간을 지우면 표식도
 * 함께 사라진다.
 */
@Entity(
    tableName = "focus_record_upload_state",
    foreignKeys = [
        ForeignKey(
            entity = FocusRecordEntity::class,
            parentColumns = ["id"],
            childColumns = ["record_id"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
)
data class FocusRecordUploadStateEntity(
    @PrimaryKey
    @ColumnInfo(name = "record_id")
    val recordId: String,
    /** 업로드를 확인한 시각(UTC ISO-8601 밀리초). 서버가 정한 값이 아니라 기기의 확인 시점이다. */
    @ColumnInfo(name = "uploaded_at")
    val uploadedAt: String,
)
