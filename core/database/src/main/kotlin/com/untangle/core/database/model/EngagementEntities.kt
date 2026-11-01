package com.untangle.core.database.model

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

/**
 * 서버 engagement batch로 보낼 이벤트 한 건. 순번·발생 시각·속성은 처음 기록한 값을 재전송에도 그대로 쓴다.
 * `installation_id`가 null인 행은 설치 채택 전에 쌓인 것이다.
 */
@Entity(
    tableName = "engagement_events",
    indices = [Index(value = ["installation_id", "sequence"], unique = true)],
)
data class EngagementEventEntity(
    @PrimaryKey
    @ColumnInfo(name = "event_id")
    val eventId: String,
    @ColumnInfo(name = "installation_id")
    val installationId: String?,
    val sequence: Long,
    /** 서버 wire 값(`task_completion_changed` 등). */
    val type: String,
    /** UTC ISO 밀리초. */
    @ColumnInfo(name = "occurred_at")
    val occurredAt: String,
    /** 서버 `properties` 객체의 JSON 문자열. */
    val properties: String,
    @ColumnInfo(name = "rejected_reason")
    val rejectedReason: String?,
)

/** 한 행(`id` = 0)뿐이다. 순번은 설치 id가 바뀔 때만 1로 돌아간다. */
@Entity(tableName = "engagement_cursor")
data class EngagementCursorEntity(
    @PrimaryKey
    val id: Int,
    @ColumnInfo(name = "installation_id")
    val installationId: String?,
    @ColumnInfo(name = "next_sequence")
    val nextSequence: Long,
    /** 지금 전면 사용 구간의 id. 전면이 아니면 null. */
    @ColumnInfo(name = "session_id")
    val sessionId: String?,
)

/** 지금 진행 중인 편집·집중 표면. 프로세스가 시작되면 모두 비운다. */
@Entity(tableName = "engagement_activity")
data class EngagementActivityEntity(
    @PrimaryKey
    val source: String,
    /** `editing` 또는 `focusing`. */
    val kind: String,
)

internal fun engagementProperties(vararg fields: Pair<String, Any?>): String =
    fields.joinToString(separator = ",", prefix = "{", postfix = "}") { (key, value) -> "${jsonValue(key)}:${jsonValue(value)}" }

private fun jsonValue(value: Any?): String = when (value) {
    null -> "null"
    is Boolean -> value.toString()
    else -> "\"" + value.toString().replace("\\", "\\\\").replace("\"", "\\\"") + "\""
}
