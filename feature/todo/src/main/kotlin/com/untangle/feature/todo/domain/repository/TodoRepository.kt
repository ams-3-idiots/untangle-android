package com.untangle.feature.todo.domain.repository

import com.untangle.feature.todo.domain.model.revisit.RevisitRecord
import com.untangle.feature.todo.domain.model.todo.Importance
import com.untangle.feature.todo.domain.model.todo.Subtask
import com.untangle.feature.todo.domain.model.todo.TaskStatus
import com.untangle.feature.todo.domain.model.todo.Todo
import kotlinx.coroutines.flow.Flow
import java.time.LocalTime

internal interface TodoRepository {

    /**
     * 홈 목록은 **한 스트림**이다 — active·done이 같은 방출에 실려 오고 [Todo.status]로 갈린다.
     * 스트림을 둘로 나누면 status 전이 때 각 스트림이 따로 재방출되어 한 행이 양쪽에 동시에 존재하는
     * 중간 상태가 새어 나가고, 같은 key 공간을 쓰는 목록이 중복 키로 죽는다.
     *
     * [day] = 논리적 날짜 `'YYYY-MM-DD'`(새벽 4시 경계). 순서는 active 블록(중요도 high→low) 뒤에
     * done 블록. `subtasks = emptyList()` — 자식 조인은 UseCase 소관.
     */
    fun observeHomeTasks(day: String): Flow<List<Todo>>

    /** 부모 구분 없는 하위 행 **전체** — [Subtask.parentId]로 UseCase가 groupBy 조인한다. */
    fun observeSubtasks(): Flow<List<Subtask>>

    /** 홈과 달리 **날짜 필터가 없다** — 보관함은 전체 기간을 모아 보는 화면이다. */
    fun observeArchived(): Flow<List<Todo>>

    /**
     * 항상 [TaskStatus.ACTIVE] + **고정 [Importance.LOW]** — 지정 UI가 없다(컬럼은 공동 스키마라
     * 유지, AI/서버 기입 값과 구분). 생성 UUID를 돌려주는 이유는 추가 직후 편집 시트 직행 때문.
     */
    suspend fun add(
        title: String,
        estimatedMinutes: Int?,
        parentId: String? = null,
        memo: String? = null,
    ): String

    /**
     * title/memo/estimatedMinutes만 쓰는 부분 편집 — 행 전체를 갈면 도메인 모델이 들지 않는 필드가
     * 날아가고, importance는 AI/서버 기입 값이 사용자 편집에 살아남아야 한다.
     */
    suspend fun updateDetails(id: String, title: String, memo: String?, estimatedMinutes: Int?)

    /** title 단독의 더 좁은 부분 update — 빈 제목 필터는 상류 소관. */
    suspend fun updateTitle(id: String, title: String)

    /**
     * `remind_at`만 쓰는 부분 update — 시각 지정은 콘텐츠 편집이 아니라 `edited_at`을 건드리면
     * AI locked 판별 마커에 걸린다. `parent_id`가 있는 행에는 쓰지 않는다(뜻이 미결정).
     *
     * @return 저장 여부. 지난 시각은 저장하지 않고 `false`, `null`은 알림 해제이며 `true`.
     */
    suspend fun setRemindAt(id: String, at: LocalTime?): Boolean

    /** 체크 토글 / 보관 전용 — 보관함 되돌리기는 [restore]가 담당한다. */
    suspend fun setStatus(id: String, status: TaskStatus)

    /**
     * 상태와 함께 **배정일도 오늘로** 찍는다. [setStatus]로 상태만 뒤집으면 지난 날짜에 묶인 활성
     * 행이 홈(오늘 정확 일치)에도 보관함에도 없는 미아가 된다.
     */
    suspend fun restore(id: String)

    /** soft delete — 하드 DELETE는 모바일 계약 금지. */
    suspend fun delete(id: String)

    /**
     * 오늘 **이전 마지막 활동일**의 기록 — "어제"가 아니다: 며칠을 쉬었어도 마지막으로 배정했던
     * 날을 되짚는다. `null` = 이전 활동일 없음 또는 그 날 행이 안 남음.
     */
    suspend fun lastDayRecord(today: String): RevisitRecord?

    /**
     * [archiveStaleActive]가 지금 보관할 행들 — 일괄 UPDATE는 **어떤 행이 바뀌었는지 남기지 않고**
     * DB엔 상태 이력도 없으므로, 보관 **직전에** 읽어 두지 않으면 미룸의 증거가 사라진다.
     */
    suspend fun staleActive(today: String): List<Todo>

    /** 지난 날짜 배정분 중 아직 활성인 할 일 일괄 보관 — 오늘 배정분 불변. */
    suspend fun archiveStaleActive(today: String)

    fun observeLastRevisitDay(): Flow<String?>

    suspend fun setLastRevisitDay(day: String)
}
