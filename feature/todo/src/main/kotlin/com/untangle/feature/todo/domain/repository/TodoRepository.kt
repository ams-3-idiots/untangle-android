package com.untangle.feature.todo.domain.repository

import com.untangle.core.common.model.Importance
import com.untangle.core.common.model.TaskStatus
import com.untangle.feature.todo.domain.model.revisit.RevisitRecord
import com.untangle.feature.todo.domain.model.todo.Subtask
import com.untangle.feature.todo.domain.model.todo.Todo
import kotlinx.coroutines.flow.Flow

/**
 * Feature-scoped repository abstraction for the "할 일"(홈) slice (TEA-295). Declared in
 * `domain/repository/` so use cases depend only on this interface; the local-only implementation
 * ([com.untangle.feature.todo.data.repository.TodoRepositoryImpl]) lives in `data/repository/`
 * and is bound via `@Binds`. That implementation is **thin** (#108): it just maps each raw
 * `TaskDao` stream through the `data/mapper/` ACL — the sectioning/join into a home snapshot moved
 * up to [com.untangle.feature.todo.domain.usecase.ObserveHomeTodosUseCase]. It still owns the
 * write-side concerns the #95 contract makes the feature responsible for: Entity↔domain mapping,
 * UUID id generation, the pinned UTC ISO-8601-ms timestamp stamping and soft delete. presentation/
 * domain only ever see pure [Todo]/[Subtask] domain values, never `TaskEntity`. [Importance]/
 * [TaskStatus] are the shared core:common types (#110).
 *
 * Todo is **offline-only**: Room is the single source of truth and there is no server sync. Reads
 * are reactive [Flow] (Room re-emits on every write); writes are `suspend`. Stays `internal` —
 * the vertical slice never exposes its data layer.
 */
internal interface TodoRepository {

    /**
     * Active top-level tasks (parents only), already ordered importance high→low (DAO `CASE`).
     * Each [Todo] carries `subtasks = emptyList()` — the children are joined on in
     * [com.untangle.feature.todo.domain.usecase.ObserveHomeTodosUseCase]. Re-emits on any write.
     *
     * [day]는 **논리적 날짜** `'YYYY-MM-DD'`(새벽 4시 경계 — core:common `logicalTodayKey`)로,
     * 그 날에 배정된(`planned_for`) 행만 통과시킨다. 홈은 "오늘"만 보여주기 때문이다 (#141).
     */
    fun observeActiveTasks(day: String): Flow<List<Todo>>

    /**
     * Completed top-level tasks (the "완료" section), parents only, `subtasks = emptyList()`.
     *
     * [day]는 [observeActiveTasks]와 같은 논리적 날짜 `'YYYY-MM-DD'` 필터다 — 어제 완료한 할 일이
     * 오늘 홈의 완료 목록에 남아 있지 않도록 (#141).
     */
    fun observeDoneTasks(day: String): Flow<List<Todo>>

    /**
     * Every subtask row (`parent_id IS NOT NULL`) across all parents, each carrying its
     * [Subtask.parentId] so the use case can `groupBy` and attach children to their parent.
     */
    fun observeSubtasks(): Flow<List<Subtask>>

    /**
     * Observe the 보관함 page: archived (status = 'archived') top-level tasks in sibling run order
     * (#99). A lean list — the 보관함 cards render title-only (restore on tap), so no subtask join
     * is needed here (each [Todo] carries `subtasks = emptyList()`). Re-emits when a task is
     * archived / restored.
     *
     * 홈과 달리 **날짜 필터가 없다**(#141) — 보관함은 전체 기간을 모아 보는 화면이고, 매일 새벽
     * 리셋으로 흘러 들어온 지난 할 일들이 여기 쌓이기 때문이다.
     */
    fun observeArchived(): Flow<List<Todo>>

    /**
     * Manually add a todo (§2 — AI-free, no network, zero latency). Always inserted as
     * [TaskStatus.ACTIVE] with a **fixed [Importance.LOW]** — there is no importance parameter since
     * #138: 우선순위 UI가 은퇴해 사용자가 지정할 경로가 자체가 없다(컬럼은 모바일 공동 스키마라
     * 유지되며, AI/서버가 넣는 값과 구분된다).
     * An optional [memo] is stored on the new row (normalised at the use-case layer). Pass a
     * non-null [parentId] to insert a **subtask** of that parent (edit sheet's [+ 하위 작업 추가],
     * §4-B follow-up) — top-level todos leave it `null`. The implementation generates the UUID id,
     * stamps `createdAt`/`updatedAt` and claims the next `sort_order` gap slot (#95).
     *
     * Returns the new row's generated UUID id so the add sheet's [⋯] handoff can jump straight to
     * the edit sheet for the just-inserted todo (§4-C ③). Subtask inserts ignore it.
     */
    suspend fun add(
        title: String,
        estimatedMinutes: Int?,
        parentId: String? = null,
        memo: String? = null,
    ): String

    /**
     * Partially edit the user-editable detail fields (edit sheet, §4-B follow-up): title / memo /
     * estimatedMinutes only (**importance dropped in #138** — the sheet has no priority control, so
     * the stored value must survive an edit). Lifecycle `status`, `importance`, the non-destructive
     * AI `sourceExcerpt` and `parentId` are preserved — this is deliberately NOT an upsert
     * (whole-row replace would clobber fields the domain model doesn't carry). Being a user
     * content edit, it stamps both `edited_at` (the AI "locked" marker) and `updated_at` (#95).
     */
    suspend fun updateDetails(id: String, title: String, memo: String?, estimatedMinutes: Int?)

    /**
     * 하위작업 인라인 제목 편집 (#138) — an even narrower partial update than [updateDetails]:
     * **title only**, preserving memo / importance / estimatedMinutes / status. Like any user
     * content edit it stamps both `edited_at` and `updated_at` (#95). Blank titles are filtered
     * upstream (presentation), so the seam itself just writes what it is given.
     */
    suspend fun updateTitle(id: String, title: String)

    /** Move a single todo to a new lifecycle [status] (check-toggle / archive). */
    suspend fun setStatus(id: String, status: TaskStatus)

    /**
     * 보관함에서 되돌리기 — 상태를 [TaskStatus.ACTIVE]로 되돌리면서 **배정일을 오늘로 다시
     * 찍는다**(#141).
     *
     * [setStatus]로 상태만 뒤집으면 안 된다: 홈은 `planned_for`를 오늘과 정확 일치로 보므로,
     * 지난 날짜에 묶인 채 활성이 된 행은 홈에도(날짜 불일치) 보관함에도(더 이상 archived 아님)
     * 없는 미아가 된다. 되돌리기의 의미가 "오늘 다시 하겠다"이므로 날짜 축이 상태와 함께 움직인다.
     */
    suspend fun restore(id: String)

    /**
     * Remove a todo — a **soft delete** (#95): the implementation stamps `deleted_at` and every
     * read query filters the row out; the row itself is kept (hard DELETE is forbidden by the
     * mobile contract).
     */
    suspend fun delete(id: String)

    // ---- Revisit (#141) -------------------------------------------------------------------------

    /**
     * 오늘 이전의 **마지막 활동일**에 배정된 기록. 보여줄 게 없으면 `null`(Revisit Skip).
     *
     * "어제"가 아니라 마지막 활동일이다 — 며칠을 쉬었어도 마지막으로 할 일을 배정했던 날을 되짚는다.
     * 그 날짜 선정은 DAO(`lastRecordDay`)가, 그 날 행들을 [RevisitRecord]로 접는 매핑은 이 피처의
     * `data/`가 소유한다. `null`이 되는 두 경우: (a) 오늘 이전 활동일 자체가 없다(첫 사용),
     * (b) 그 날 행이 하나도 남아 있지 않다(전부 삭제됨).
     *
     * @param today 논리적 오늘 `'YYYY-MM-DD'` — 이보다 **이전** 날짜만 후보가 된다.
     */
    suspend fun lastDayRecord(today: String): RevisitRecord?

    /**
     * 지난 날짜에 배정된 채 아직 활성인 할 일을 일괄 **보관** 처리한다(매일 새벽 4시 하루 리셋).
     * 오늘([today]) 배정분은 건드리지 않는다. 삭제가 아니라 보관이므로 보관함에서 되살릴 수 있다.
     */
    suspend fun archiveStaleActive(today: String)

    /**
     * 온보딩에서 저장된 사용자 이름 스트림(Revisit 인사말) — 미설정/blank는 `null`.
     * 공유 prefs SSOT(core:datastore, 계약 §3-A)를 읽기만 한다. feature:chat의 `observeUserName`
     * 선례와 같은 seam이다.
     */
    fun observeUserName(): Flow<String?>

    /**
     * Revisit을 마지막으로 보여준 **논리 날짜** `'YYYY-MM-DD'` 스트림 — 한 번도 안 보여줬으면 `null`.
     * "오늘 이미 봤는가"의 단일 판정 근거다.
     */
    fun observeLastRevisitDay(): Flow<String?>

    /** Revisit 표시 이력을 [day](논리 날짜)로 기록한다 — 같은 날 재진입 시 다시 뜨지 않도록. */
    suspend fun setLastRevisitDay(day: String)
}
