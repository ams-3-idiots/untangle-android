package com.untangle.core.database.dao

import androidx.room.Dao
import androidx.room.Query
import androidx.room.Transaction
import com.untangle.core.database.model.EngagementCursorEntity
import com.untangle.core.database.model.EngagementEventEntity
import com.untangle.core.database.model.engagementProperties
import kotlinx.coroutines.flow.Flow

/**
 * engagement batch 대기열. 이벤트 insert는 언제나 순번 증가와 한 트랜잭션이다. 완료 이벤트는 `tasks` 쓰기와
 * 묶여야 해서 [TaskDao]의 상태 래퍼가 남긴다.
 */
@Dao
abstract class EngagementDao {

    @Query("SELECT * FROM engagement_cursor WHERE id = 0")
    abstract suspend fun getCursor(): EngagementCursorEntity?

    @Query("SELECT * FROM engagement_cursor WHERE id = 0")
    abstract fun observeCursor(): Flow<EngagementCursorEntity?>

    /** 보낼 차례인 행. 거절된 행은 원인을 확인할 때까지 남기되 보내지 않는다. */
    @Query("SELECT * FROM engagement_events WHERE rejected_reason IS NULL ORDER BY sequence LIMIT :limit")
    abstract suspend fun getPending(limit: Int): List<EngagementEventEntity>

    @Query("DELETE FROM engagement_events WHERE event_id IN (:eventIds)")
    abstract suspend fun delete(eventIds: List<String>)

    /**
     * 순번이 큰 [keep]건만 남긴다 — 설치가 없거나 오프라인이거나 거절된 행은 지워지지 않고 쌓인다. 거절 행도 다시
     * 보내지 않으므로 서버는 이미 빠진 순번을 받는다.
     */
    @Query(
        """
        DELETE FROM engagement_events WHERE event_id NOT IN
            (SELECT event_id FROM engagement_events ORDER BY sequence DESC LIMIT :keep)
        """,
    )
    abstract suspend fun trimTo(keep: Int)

    @Query("UPDATE engagement_events SET rejected_reason = :reason WHERE event_id = :eventId")
    abstract suspend fun markRejected(eventId: String, reason: String)

    /**
     * 커서가 설치 id를 모르면 쌓인 행이 그 id를 이어받고, 다른 id였으면 쌓인 행을 지우고 순번을 1부터 다시 센다 —
     * 서버 순번은 설치 id마다다.
     */
    @Transaction
    open suspend fun adoptInstallation(installationId: String) {
        ensureCursor()
        val current = checkNotNull(getCursor()).installationId
        if (current == installationId) return
        if (current == null) {
            assignInstallationToUnowned(installationId)
        } else {
            deleteAllEvents()
            resetSequence()
        }
        setInstallationId(installationId)
    }

    @Transaction
    open suspend fun startSession(sessionId: String, eventId: String, occurredAt: String) {
        ensureCursor()
        setSessionId(sessionId)
        record(eventId, "app_foregrounded", occurredAt, engagementProperties("sessionId" to sessionId))
    }

    /** 열린 사용 구간이 없으면 아무것도 남기지 않는다. */
    @Transaction
    open suspend fun endSession(eventId: String, occurredAt: String) {
        val sessionId = getCursor()?.sessionId ?: return
        record(eventId, "app_backgrounded", occurredAt, engagementProperties("sessionId" to sessionId))
        setSessionId(null)
    }

    /** 전면 사용 구간 밖(위젯·배경 조회)에서는 남기지 않는다. */
    @Transaction
    open suspend fun recordTodayTasksViewed(targetDay: String, eventId: String, occurredAt: String) {
        val sessionId = getCursor()?.sessionId ?: return
        record(
            eventId,
            "today_tasks_viewed",
            occurredAt,
            engagementProperties("sessionId" to sessionId, "targetDay" to targetDay),
        )
    }

    /** 상태 관측 이벤트처럼 세션과 묶이지 않는 이벤트. [properties]는 서버 `properties` 객체의 JSON이다. */
    @Transaction
    open suspend fun recordEvent(type: String, properties: String, eventId: String, occurredAt: String) {
        record(eventId, type, occurredAt, properties)
    }

    @Query("INSERT OR REPLACE INTO engagement_activity (source, kind) VALUES (:source, :kind)")
    abstract suspend fun setActivity(source: String, kind: String)

    @Query("DELETE FROM engagement_activity WHERE source = :source")
    abstract suspend fun clearActivity(source: String)

    @Query("SELECT EXISTS(SELECT 1 FROM engagement_activity WHERE kind = :kind)")
    abstract fun observeActivity(kind: String): Flow<Boolean>

    /**
     * 계정이 바뀌면 앞 계정의 미전송 이벤트와 사용 구간을 버리고, 새 이벤트는 다음 설치 id가 채택할 때까지 주인 없이
     * 쌓는다. 전면이면 호출자가 새 계정의 사용 구간을 연다.
     */
    @Transaction
    open suspend fun resetQueue() {
        ensureCursor()
        deleteAllEvents()
        clearInstallation()
        setSessionId(null)
    }

    /** 지난 프로세스의 편집·집중·사용 구간은 이어지지 않는다. 앱 진입·이탈 이벤트를 합성하지 않는다. */
    @Transaction
    open suspend fun resetForProcessStart() {
        deleteAllActivity()
        setSessionId(null)
    }

    @Query("INSERT OR IGNORE INTO engagement_cursor (id, next_sequence) VALUES (0, 1)")
    internal abstract suspend fun ensureCursor()

    @Query(
        """
        INSERT INTO engagement_events (event_id, installation_id, sequence, type, occurred_at, properties)
        SELECT :eventId, installation_id, next_sequence, :type, :occurredAt, :properties
        FROM engagement_cursor WHERE id = 0
        """,
    )
    internal abstract suspend fun insertEvent(eventId: String, type: String, occurredAt: String, properties: String)

    @Query("UPDATE engagement_cursor SET next_sequence = next_sequence + 1 WHERE id = 0")
    internal abstract suspend fun advanceSequence()

    @Query("UPDATE engagement_cursor SET session_id = :sessionId WHERE id = 0")
    internal abstract suspend fun setSessionId(sessionId: String?)

    @Query("UPDATE engagement_cursor SET installation_id = :installationId WHERE id = 0")
    internal abstract suspend fun setInstallationId(installationId: String)

    @Query("UPDATE engagement_cursor SET installation_id = NULL, next_sequence = 1 WHERE id = 0")
    internal abstract suspend fun clearInstallation()

    @Query("UPDATE engagement_cursor SET next_sequence = 1 WHERE id = 0")
    internal abstract suspend fun resetSequence()

    @Query("UPDATE engagement_events SET installation_id = :installationId WHERE installation_id IS NULL")
    internal abstract suspend fun assignInstallationToUnowned(installationId: String)

    @Query("DELETE FROM engagement_events")
    internal abstract suspend fun deleteAllEvents()

    @Query("DELETE FROM engagement_activity")
    internal abstract suspend fun deleteAllActivity()
}

private suspend fun EngagementDao.record(eventId: String, type: String, occurredAt: String, properties: String) {
    ensureCursor()
    insertEvent(eventId, type, occurredAt, properties)
    advanceSequence()
}
