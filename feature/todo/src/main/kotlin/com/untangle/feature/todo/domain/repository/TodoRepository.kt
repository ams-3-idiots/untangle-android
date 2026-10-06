package com.untangle.feature.todo.domain.repository

import com.untangle.feature.todo.domain.model.TaskStatus
import com.untangle.feature.todo.domain.model.HomeCardState
import com.untangle.feature.todo.domain.model.HomeViewMode
import com.untangle.feature.todo.domain.model.NextOrigin
import com.untangle.feature.todo.domain.model.Todo
import kotlinx.coroutines.flow.Flow
import java.time.Instant

internal interface TodoRepository {

    /**
     * 홈 목록은 **한 스트림**이다 — active·done이 같은 방출에 실려 오고 [Todo.status]로 갈린다.
     * 스트림을 둘로 나누면 status 전이 때 각 스트림이 따로 재방출되어 한 행이 양쪽에 동시에 존재하는
     * 중간 상태가 새어 나가고, 같은 key 공간을 쓰는 목록이 중복 키로 죽는다.
     *
     * 날짜 없는 상위 할 일과 그 하위 할 일만 담는다. 순서는 active 블록(중요도 high→low) 뒤에
     * done 블록. 각 [Todo.subtasks]는 이미 채워져 방출된다.
     */
    fun observeHomeTasks(): Flow<List<Todo>>

    /**
     * 사용자가 카드 뷰에서 바꾼 지금·다음과 뷰 모드. [observeHomeTasks]와 다른 저장소에 있어 화면이
     * 두 스트림을 합친다 — 할 일 행과 수명이 다르고(하루 경계로 버린다) 공동 DDL을 건드리지 않는다.
     *
     * 하루가 지난 값은 여기서 이미 걸러져 [HomeCardState.Derived]로 온다.
     */
    fun observeHomeCardState(): Flow<HomeCardState>

    /**
     * 완료·교환·고르기가 지금·다음을 한 번에 쓴다. 뷰 모드는 건드리지 않는다.
     *
     * @param sentBackCounts 교환만 넘긴다 — 맞바꿈과 그 행동의 횟수 +1 이 한 번의 쓰기여야 둘이 갈린
     *   방출이 없다. null 이면 횟수 맵을 그대로 둔다.
     */
    suspend fun setNowNext(
        nowActionId: String?,
        nextActionId: String?,
        nextOrigin: NextOrigin?,
        sentBackCounts: Map<String, Int>? = null,
    )

    /** 재협상 시트의 답이 그 행동의 횟수를 0 으로 돌릴 때 쓴다. 지금·다음은 건드리지 않는다. */
    suspend fun setSentBackCounts(sentBackCounts: Map<String, Int>)

    suspend fun setViewMode(mode: HomeViewMode)

    /** 홈과 달리 **날짜 필터가 없다** — 보관함은 전체 기간을 모아 보는 화면이다. */
    fun observeArchived(): Flow<List<Todo>>

    /**
     * 항상 [TaskStatus.ACTIVE] + **고정 importance 코드 3(LOW)** — 지정 UI가 없다(컬럼은 공동
     * 스키마라 유지, AI/서버 기입 값과 구분). 생성 UUID를 돌려주는 이유는 추가 직후 편집 시트 직행
     * 때문.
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
    suspend fun setRemindAt(id: String, remindAt: Instant?): Boolean

    /** 체크 토글 / 보관 전용 — 보관함 되돌리기는 [restore]가 담당한다. */
    /**
     * 하위 작업 행을 [TaskStatus.DONE] 으로 쓰면 형제가 전부 done 일 때 부모도 done 이 된다 — 하위를 다
     * 끝내면 할 일이 끝난 것이다. 그렇게 완료된 부모의 id 를 돌려주고, 그 밖에는 null 이다.
     */
    suspend fun setStatus(id: String, status: TaskStatus): String?

    /**
     * 상태와 함께 **배정일도 오늘로** 찍는다. [setStatus]로 상태만 뒤집으면 지난 날짜에 묶인 활성
     * 행이 날짜별 조회(정확 일치)에도 보관함에도 없는 미아가 된다.
     * @return 미삭제 최상위 보관 행이 실제로 복원됐으면 `true`.
     */
    suspend fun restore(id: String): Boolean

    /** soft delete — 하드 DELETE는 모바일 계약 금지. */
    suspend fun delete(id: String)

    /**
     * 오늘 **이전 마지막 활동일**에 배정됐던 할 일 전체 — "어제"가 아니다: 며칠을 쉬었어도 마지막으로
     * 배정했던 날을 되짚는다. 빈 목록 = 이전 활동일 없음 또는 그 날 행이 안 남음.
     */
    suspend fun lastDayTodos(): List<Todo>

    /** 논리적 오늘에 놓인 상위 할 일(활성·완료 포함, 보관·삭제 제외)이 있는가. */
    suspend fun hasTodayTodos(): Boolean

    /**
     * 지난 날짜 배정분 중 아직 활성인 할 일 일괄 보관 — 오늘 배정분 불변.
     *
     * @return 보관 **직전에** 읽은 그 행들(하위작업 포함). 읽기에 실패하면 보관은 그대로 하고 빈 목록.
     */
    suspend fun archiveStaleActive(): List<Todo>

    suspend fun wasRevisitShownToday(): Boolean

    suspend fun markRevisitShownToday()
}
