package com.untangle.feature.todo.domain.repository

import com.untangle.feature.todo.domain.model.TaskStatus
import com.untangle.feature.todo.domain.model.Todo
import kotlinx.coroutines.flow.Flow
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime

internal interface TodoRepository {

    /**
     * Inbox 목록은 **한 스트림**이다 — active·done이 같은 방출에 실려 오고 [Todo.status]로 갈린다.
     * 스트림을 둘로 나누면 status 전이 때 각 스트림이 따로 재방출되어 한 행이 양쪽에 동시에 존재하는
     * 중간 상태가 새어 나가고, 같은 key 공간을 쓰는 목록이 중복 키로 죽는다.
     *
     * 날짜 없는 상위 할 일과 그 하위 할 일만 담는다. 순서는 active 블록(중요도 high→low) 뒤에
     * done 블록. 각 [Todo.subtasks]는 이미 채워져 방출된다.
     *
     * @param doneSince 이 날짜 자정 이후에 완료한 행만 done 블록에 남긴다.
     */
    fun observeInboxTasks(doneSince: LocalDate): Flow<List<Todo>>

    /**
     * 항상 [TaskStatus.ACTIVE] + **고정 importance 코드 3(LOW)** — 지정 UI가 없다(컬럼은 공동
     * 스키마라 유지, AI/서버 기입 값과 구분). 생성 UUID를 돌려주는 이유는 호출자가 그 행을 가리켜야
     * 해서다(`task_created`의 id, Inbox 방출 대기, 하위 상태 쓰기).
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
     * 하위 작업 행을 [TaskStatus.DONE] 으로 쓰면 형제가 전부 done 일 때 부모도 done 이 된다 — 하위를 다
     * 끝내면 할 일이 끝난 것이다. 그렇게 부모가 함께 완료됐으면 true 를 돌려준다.
     */
    suspend fun setStatus(id: String, status: TaskStatus): Boolean

    /**
     * 여러 행에 같은 날짜·시작 시각을, 알림은 행마다([remindAts] 키가 대상 id, `null`은 해제) 한 트랜잭션·한 시각으로
     * 쓴다. `edited_at`은 건드리지 않는다. `day`가 `null`이면 `startTime`도 `null`이어야 한다 — 날짜 없는 시각은
     * `TaskDao`가 거절한다.
     *
     * @return 알림을 거절한 id 집합. 저장된 값과 다른 지난 알림은 null로 써서 해제한다(날짜·시작 시각은 쓴다).
     */
    suspend fun setSchedules(day: LocalDate?, startTime: LocalTime?, remindAts: Map<String, Instant?>): Set<String>

    /**
     * soft delete — 하드 DELETE는 모바일 계약 금지. 부모와 자식을 같은 시각으로 지우고 그 삭제 시각을
     * 돌려준다.
     */
    suspend fun delete(id: String): String

    /** [delete]를 한 트랜잭션·한 시각으로 여러 행에 쓰고 그 삭제 시각을 돌려준다. */
    suspend fun deleteAll(ids: List<String>): String

    /** [delete]·[deleteAll]이 돌려준 [deletedAt]으로 지운 행만 되살린다. */
    suspend fun restoreAll(ids: List<String>, deletedAt: String)

    /** 형제 [ids]를 이 순서로 저장한다. [ids]에 없는 형제와의 앞뒤는 그대로다. */
    suspend fun reorder(ids: List<String>)

    fun observeDoneHidden(): Flow<Boolean>

    suspend fun setDoneHidden(hidden: Boolean)

    suspend fun isReviewPrompted(): Boolean

    suspend fun markReviewPrompted()

    /** 할 일을 완료한 논리적 날짜의 수. 완료를 되돌리거나 지운 행은 세지 않는다. */
    suspend fun countCompletedDays(): Int
}
