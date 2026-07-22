package com.untangle.feature.todo.data.repository

import com.untangle.core.common.model.Importance
import com.untangle.core.common.model.TaskStatus
import com.untangle.core.common.time.logicalTodayKey
import com.untangle.core.common.time.utcNowIsoMillis
import com.untangle.core.database.dao.TaskDao
import com.untangle.core.database.model.TaskEntity
import com.untangle.core.datastore.user.UserPreferencesDataSource
import com.untangle.feature.todo.data.mapper.toCode
import com.untangle.feature.todo.data.mapper.toDomain
import com.untangle.feature.todo.data.mapper.toRevisitEntry
import com.untangle.feature.todo.data.mapper.toSubtask
import com.untangle.feature.todo.domain.model.revisit.RevisitRecord
import com.untangle.feature.todo.domain.model.todo.Subtask
import com.untangle.feature.todo.domain.model.todo.Todo
import com.untangle.feature.todo.domain.repository.TodoRepository
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import java.time.LocalDate
import java.util.UUID
import javax.inject.Inject

/**
 * Local-only [TodoRepository] backed entirely by the Room [TaskDao] — todo is **offline-only**,
 * with Room as the single source of truth and no server sync (the demo remote/sync layer was
 * removed in #92). Runs on the mobile-agreed `tasks` schema (#95): UUID String ids, integer
 * importance codes, lowercase status strings, gap-ordered `sort_order` and soft deletes.
 *
 * The [TaskDao] is injected from the Hilt graph provided by core:database; this feature declares
 * `implementation(projects.core.database)` in its own build script per the
 * module-dependency-contract (features may depend on core:database directly, and only when
 * actually used).
 *
 * **Thin** (#108): each read just maps a single raw DAO stream through the `data/mapper/` ACL —
 * there is no `combine`/`groupBy` here. The active/done streams map their parent rows (with
 * `subtasks = emptyList()`), and [observeSubtasks] maps the flat child stream to [Subtask]s;
 * [com.untangle.feature.todo.domain.usecase.ObserveHomeTodosUseCase] joins children onto parents.
 * The write side still owns the #95 feature responsibilities: **UUID id generation**
 * ([UUID.randomUUID] on insert), **timestamp stamping** in the pinned UTC ISO-8601-ms format
 * (core:common [utcNowIsoMillis] — no local copy, #108), **`sort_order` slot claiming**
 * ([TaskDao.nextSortOrder]) and **soft delete** ([TaskDao.softDelete]). Domain↔column enum mapping
 * is the `data/mapper/TaskMapper.kt` ACL ([toCode]/[toDomain]/[toSubtask]).
 *
 * Revisit·하루 리셋(#141)으로 두 가지가 더해졌다: 쓰기 시 `planned_for`(논리적 오늘) 스탬프와,
 * "Revisit을 마지막으로 보여준 날"을 들고 있는 공유 prefs([UserPreferencesDataSource], core:datastore
 * = SSOT). prefs는 Room과 나란한 또 하나의 로컬 datasource일 뿐이라 여기서 조합하고, 그 타입은
 * `data/` 밖으로 새지 않는다(feature:chat의 이름 소비 선례).
 */
internal class TodoRepositoryImpl @Inject constructor(
    private val dao: TaskDao,
    private val userPreferences: UserPreferencesDataSource,
) : TodoRepository {

    // Active/done parents only — subtasks joined on in the use case; each parent maps with an
    // empty subtask list here (thin stream map, #108). [day]는 논리적 오늘 'YYYY-MM-DD' —
    // 홈은 그 날 배정분(planned_for)만 본다(#141). 필터 자체는 DAO 쿼리 소관이라 그대로 위임한다.
    override fun observeActiveTasks(day: String): Flow<List<Todo>> =
        dao.observeActive(day).map { rows -> rows.map(TaskEntity::toDomain) }

    override fun observeDoneTasks(day: String): Flow<List<Todo>> =
        dao.observeDone(day).map { rows -> rows.map(TaskEntity::toDomain) }

    // Flat child stream (all parents), each carrying its parentId for the use case's groupBy.
    override fun observeSubtasks(): Flow<List<Subtask>> =
        dao.observeSubtasks().map { rows -> rows.map(TaskEntity::toSubtask) }

    // 보관함 page (#99): a lean title-only list — maps each parent row through the same ACL.
    override fun observeArchived(): Flow<List<Todo>> =
        dao.observeArchived().map { rows -> rows.map(TaskEntity::toDomain) }

    /**
     * Inserts with a **fixed [Importance.LOW]** code (#138). 우선순위 UI가 은퇴해 사용자가 값을
     * 지정할 경로가 없으므로 도메인 파라미터도 없앴다 — 컬럼 자체는 모바일 공동 스키마(#95)라
     * 유지되고, 여기서 쓰는 LOW는 "사용자가 만든 할 일"을 뜻한다(AI/서버가 채우는 값과 구분).
     */
    override suspend fun add(
        title: String,
        estimatedMinutes: Int?,
        parentId: String?,
        memo: String?,
    ): String {
        val id = UUID.randomUUID().toString()
        val now = utcNowIsoMillis()
        dao.upsert(
            TaskEntity(
                id = id,
                title = title,
                memo = memo,
                importance = Importance.LOW.toCode(),
                estimatedMinutes = estimatedMinutes,
                status = TaskStatus.ACTIVE.toCode(),
                parentId = parentId,
                // 배정일 = 논리적 오늘(새벽 4시 경계, #141). 하위작업(parentId != null)도 똑같이
                // 오늘로 찍는다 — 홈 쿼리는 부모만 필터하므로 동작에는 영향이 없지만, 축이 비어
                // 있는 행(planned_for = NULL)을 남기지 않기 위해서다.
                plannedFor = logicalTodayKey(),
                // Claim the next gap slot among the new row's siblings BEFORE the insert — with a
                // UUID PK, insertion order is carried by sort_order, not by the id.
                sortOrder = dao.nextSortOrder(parentId),
                createdAt = now,
                updatedAt = now,
            ),
        )
        return id
    }

    override suspend fun updateDetails(
        id: String,
        title: String,
        memo: String?,
        estimatedMinutes: Int?,
    ) {
        // A user content edit: stamp BOTH edited_at (the AI "locked" marker) and updated_at.
        // importance is no longer part of the update (#138) — the stored code survives the edit.
        val now = utcNowIsoMillis()
        dao.updateDetails(
            id = id,
            title = title,
            memo = memo,
            estimatedMinutes = estimatedMinutes,
            editedAt = now,
            updatedAt = now,
        )
    }

    /**
     * 하위작업 인라인 제목 편집 (#138): a narrow partial update that preserves memo / importance /
     * estimate / status — same edited_at + updated_at stamping as any other user content edit.
     */
    override suspend fun updateTitle(id: String, title: String) {
        val now = utcNowIsoMillis()
        dao.updateTitle(id = id, title = title, editedAt = now, updatedAt = now)
    }

    override suspend fun setStatus(id: String, status: TaskStatus) =
        // A status flip is not a content edit: refresh updated_at only (edited_at untouched).
        dao.setStatus(id, status.toCode(), utcNowIsoMillis())

    override suspend fun restore(id: String) =
        // 되돌리기는 상태 + 배정일을 함께 옮긴다 — 자세한 근거는 인터페이스 KDoc 참조 (#141).
        dao.restore(id, plannedFor = logicalTodayKey(), updatedAt = utcNowIsoMillis())

    override suspend fun delete(id: String) {
        // Soft delete (#95): stamp deleted_at (+ updated_at) — the row stays, reads filter it out.
        val now = utcNowIsoMillis()
        dao.softDelete(id, deletedAt = now, updatedAt = now)
    }

    // ---- Revisit (#141) -------------------------------------------------------------------------

    override suspend fun lastDayRecord(today: String): RevisitRecord? {
        // (a) 오늘 이전의 마지막 활동일 — 며칠을 건너뛰었어도 마지막으로 배정했던 날. 없으면 Skip.
        val lastDay = dao.lastRecordDay(today) ?: return null
        // (b) 그 날 행이 전부 사라졌으면(삭제 등) 보여줄 게 없다 → Skip.
        val rows = dao.getTasksPlannedFor(lastDay)
        if (rows.isEmpty()) return null
        // 저장 포맷(String) → 도메인(LocalDate) 경계. 이 컬럼을 쓰는 곳은 이 피처뿐이라 값은 항상
        // 'YYYY-MM-DD'지만, 파싱 실패로 화면을 죽이지는 않는다 — 매퍼의 방어적 degrade와 같은 결로
        // Skip 처리한다.
        val day = runCatching { LocalDate.parse(lastDay) }.getOrNull() ?: return null
        return RevisitRecord(day = day, entries = rows.map(TaskEntity::toRevisitEntry))
    }

    override suspend fun archiveStaleActive(today: String) =
        // 상태 변경(보관)이므로 updated_at만 갱신한다 — 콘텐츠 편집이 아니라 edited_at은 건드리지
        // 않는다(setStatus와 같은 규율, #95). 오늘 배정분은 DAO 쿼리가 제외한다.
        dao.archiveStaleActive(today = today, updatedAt = utcNowIsoMillis())

    // 공유 user prefs(core:datastore = SSOT)를 그대로 노출한다 — 이미 도메인 표현(String?)이라
    // 별도 번역이 필요 없고, datasource 타입은 `data/` 밖으로 새지 않는다(feature:chat 선례 #129).
    override fun observeUserName(): Flow<String?> = userPreferences.userName

    override fun observeLastRevisitDay(): Flow<String?> = userPreferences.lastRevisitDay

    override suspend fun setLastRevisitDay(day: String) = userPreferences.setLastRevisitDay(day)
}
