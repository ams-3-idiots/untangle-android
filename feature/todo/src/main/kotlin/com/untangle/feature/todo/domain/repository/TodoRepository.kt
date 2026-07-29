package com.untangle.feature.todo.domain.repository

import com.untangle.core.common.model.Importance
import com.untangle.core.common.model.TaskStatus
import com.untangle.feature.todo.domain.model.revisit.RevisitRecord
import com.untangle.feature.todo.domain.model.todo.Subtask
import com.untangle.feature.todo.domain.model.todo.Todo
import kotlinx.coroutines.flow.Flow

/** 홈 슬라이스 Repository 인터페이스 — 쓰기 계약(UUID·시각 스탬프·sort_order·soft delete)은 구현 소유. 정본: feature/todo/CLAUDE.md. */
internal interface TodoRepository {

    /**
     * 오늘([day] — 논리적 날짜 `'YYYY-MM-DD'`, 새벽 4시 경계) 배정된 활성 최상위 할 일. DAO `CASE`
     * 중요도 high→low 정렬, `subtasks = emptyList()`(자식 조인은 UseCase 소관).
     */
    fun observeActiveTasks(day: String): Flow<List<Todo>>

    /** 오늘([day]) 배정된 완료 최상위 할 일 — 같은 논리 날짜 필터(어제 완료분이 오늘 홈에 남지 않게). */
    fun observeDoneTasks(day: String): Flow<List<Todo>>

    /** 전 부모의 하위 행 전체 — [Subtask.parentId]로 UseCase가 groupBy 조인한다. */
    fun observeSubtasks(): Flow<List<Subtask>>

    /**
     * 보관함 스트림 — 홈과 달리 **날짜 필터가 없다**: 보관함은 전체 기간을 모아 보는 화면이고, 매일
     * 새벽 리셋으로 흘러온 지난 할 일이 여기 쌓인다. `subtasks = emptyList()`(제목만 렌더).
     */
    fun observeArchived(): Flow<List<Todo>>

    /**
     * 수동 추가 — 항상 [TaskStatus.ACTIVE] + **고정 [Importance.LOW]**(우선순위 UI가 없어 지정 경로
     * 자체가 없다; 컬럼은 공동 스키마라 유지 — AI/서버 기입 값과 구분). [parentId]가 있으면 하위작업
     * insert. 생성 UUID 반환 — 추가 시트 [⋯]가 편집 시트로 직행할 수 있게(하위 insert는 무시).
     */
    suspend fun add(
        title: String,
        estimatedMinutes: Int?,
        parentId: String? = null,
        memo: String? = null,
    ): String

    /**
     * 상세 시트 부분 편집 — title/memo/estimatedMinutes만 쓴다(업서트로 행 전체를 갈면 도메인 모델이
     * 안 드는 필드가 날아가고, importance는 AI/서버 기입 값이 사용자 편집에 살아남아야 한다).
     * 사용자 콘텐츠 편집이라 `edited_at`(AI locked 마커) + `updated_at` 동시 스탬프.
     */
    suspend fun updateDetails(id: String, title: String, memo: String?, estimatedMinutes: Int?)

    /** 하위작업 인라인 제목 편집 — **title 단독**의 더 좁은 부분 update(나머지 보존·동일 스탬프). 빈 제목 필터는 상류 소관. */
    suspend fun updateTitle(id: String, title: String)

    /** 상태 전이(체크 토글 / 보관) 전용 — 보관함 되돌리기는 [restore]가 담당한다. */
    suspend fun setStatus(id: String, status: TaskStatus)

    /**
     * 보관함 되돌리기 — 상태를 [TaskStatus.ACTIVE]로 되돌리며 **배정일도 오늘로** 찍는다. [setStatus]로
     * 상태만 뒤집으면 지난 날짜에 묶인 활성 행이 홈(오늘 정확 일치)에도 보관함에도 없는 미아가 된다 —
     * 되돌리기의 뜻이 "오늘 다시 하겠다"라 날짜 축이 상태와 함께 움직인다.
     */
    suspend fun restore(id: String)

    /** 삭제 — soft delete(`deleted_at` 스탬프, 하드 DELETE는 모바일 계약 금지). */
    suspend fun delete(id: String)

    // ---- Revisit --------------------------------------------------------------------------------

    /**
     * 오늘([today]) **이전 마지막 활동일**의 기록 — "어제"가 아니다: 며칠을 쉬었어도 마지막으로
     * 배정했던 날을 되짚는다. `null` = Skip — (a) 이전 활동일 없음(첫 사용) (b) 그 날 행이 안 남음.
     */
    suspend fun lastDayRecord(today: String): RevisitRecord?

    /**
     * [archiveStaleActive]가 지금 보관할 행들(하위작업 포함) — 일괄 UPDATE는 갱신 건수만 돌려주고
     * **어떤 행이 바뀌었는지 남기지 않는다**. 미룸은 가설 판정의 핵심 증거인데 DB엔 상태 이력이
     * 없으므로(`updated_at` 하나뿐), 보관 **직전에** 읽어 두지 않으면 그 사실이 사라진다.
     */
    suspend fun staleActive(today: String): List<Todo>

    /** 지난 날짜 배정분 중 아직 활성인 할 일 일괄 **보관**(하루 리셋) — 오늘([today]) 배정분 불변. 보관이라 되살릴 수 있다. */
    suspend fun archiveStaleActive(today: String)

    /** 온보딩 저장 사용자 이름(Revisit 인사말) — 미설정/blank는 `null`. 공유 prefs SSOT 읽기 전용. */
    fun observeUserName(): Flow<String?>

    /** Revisit을 마지막으로 보여준 논리 날짜 `'YYYY-MM-DD'`(없으면 `null`) — "오늘 이미 봤는가"의 단일 판정 근거. */
    fun observeLastRevisitDay(): Flow<String?>

    /** Revisit 표시 이력을 [day](논리 날짜)로 기록한다 — 같은 날 재진입 시 다시 뜨지 않도록. */
    suspend fun setLastRevisitDay(day: String)
}
