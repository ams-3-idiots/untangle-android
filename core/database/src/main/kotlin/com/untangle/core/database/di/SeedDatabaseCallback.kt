package com.untangle.core.database.di

import androidx.room.RoomDatabase
import androidx.sqlite.db.SupportSQLiteDatabase
import com.untangle.core.database.UntangleDatabase
import com.untangle.core.database.model.TodoEntity
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import javax.inject.Provider

/**
 * Seeds the sample todos the very first time the database file is created.
 *
 * `onCreate` fires once — lazily, on the first DB access (a read/write), *after*
 * `build()` has returned. By then the `@Singleton` [UntangleDatabase] is already
 * built and cached by Hilt, so [database]`.get()` returns that same instance. The
 * `Provider` indirection is what breaks the DB → callback → DB construction cycle
 * (a Provider is lazy, so it isn't dereferenced during construction).
 *
 * The insert runs on a background [scope] (IO), so it never blocks the caller that
 * triggered `onCreate`. Because Room is the single source of truth, any `observeAll`
 * Flow that opened the DB simply re-emits once the seed rows land.
 */
internal class SeedDatabaseCallback(
    private val database: Provider<UntangleDatabase>,
    private val scope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.IO),
) : RoomDatabase.Callback() {

    override fun onCreate(db: SupportSQLiteDatabase) {
        super.onCreate(db)
        scope.launch {
            val dao = database.get().todoDao()
            SEED_TODOS.forEach { dao.upsert(it) }
        }
    }
}

/**
 * Initial "홈" screen content — DEMO/SAMPLE data only (TEA-295 §5, non-final spec).
 * Not a product default; exists so the home screen exercises real Room data offline.
 *
 * Ids are assigned explicitly (not autoGenerate) so subtasks can reference their
 * parent's [TodoEntity.id]: parents use ids 1..9, subtasks a higher band (101+) to
 * avoid colliding with autoGenerate for user-added rows (which continue from max+1).
 * `importance`/`status` are enum names — see [TodoEntity]. Insertion order = ascending
 * id, the tie-breaker within each importance bucket.
 *
 * Coverage (per spec §1): all 3 importance levels among active parents; two parents
 * with subtasks (distinct progress fractions + a "다음" title); two completed items;
 * one archived item; estimatedMinutes on some. No icon/tint columns (decoration is
 * derived in presentation from id).
 */
private val SEED_TODOS: List<TodoEntity> = buildList {
    // --- Top-level tasks (parentId = null) ---
    // HIGH, with subtasks (progress 2/4, next = "프로젝트 카드 컴포넌트 만들기")
    add(TodoEntity(id = 1, title = "포트폴리오 사이트 리뉴얼하기", importance = "HIGH", status = "ACTIVE", estimatedMinutes = 120))
    // HIGH, with subtasks (progress 1/3, next = "핵심 경험 3개 뽑기")
    add(TodoEntity(id = 2, title = "자기소개서 초안 쓰기", importance = "HIGH", status = "ACTIVE", estimatedMinutes = 45))
    // MEDIUM, no subtasks
    add(TodoEntity(id = 3, title = "이력서에 최신 경력 추가하기", importance = "MEDIUM", status = "ACTIVE", estimatedMinutes = 30))
    // MEDIUM, no subtasks, no estimate
    add(TodoEntity(id = 4, title = "링크드인 프로필 정리하기", importance = "MEDIUM", status = "ACTIVE"))
    // LOW
    add(TodoEntity(id = 5, title = "영어 회화 30분 — 짧게라도", importance = "LOW", status = "ACTIVE", estimatedMinutes = 30))
    // LOW, no estimate
    add(TodoEntity(id = 6, title = "방 정리해야지", importance = "LOW", status = "ACTIVE"))
    // Completed (완료 섹션) — 2건
    add(TodoEntity(id = 7, title = "이번 주 지출 정리하기", importance = "MEDIUM", status = "DONE"))
    add(TodoEntity(id = 8, title = "수연이 결혼식 축의금 보내기", importance = "LOW", status = "DONE", estimatedMinutes = 10))
    // Archived (보관함 섹션) — 1건
    add(TodoEntity(id = 9, title = "읽다 만 책 챕터 정리", importance = "LOW", status = "ARCHIVED"))

    // --- Subtasks of #1 (progress 2/4) ---
    add(TodoEntity(id = 101, title = "레퍼런스 사이트 3개 수집", importance = "MEDIUM", status = "DONE", parentId = 1))
    add(TodoEntity(id = 102, title = "메인 페이지 와이어프레임", importance = "MEDIUM", status = "DONE", parentId = 1))
    add(TodoEntity(id = 103, title = "프로젝트 카드 컴포넌트 만들기", importance = "MEDIUM", status = "ACTIVE", parentId = 1))
    add(TodoEntity(id = 104, title = "반응형 레이아웃 점검", importance = "MEDIUM", status = "ACTIVE", parentId = 1))

    // --- Subtasks of #2 (progress 1/3) ---
    add(TodoEntity(id = 111, title = "지원 회사 3곳 가치관 조사", importance = "MEDIUM", status = "DONE", parentId = 2))
    add(TodoEntity(id = 112, title = "핵심 경험 3개 뽑기", importance = "MEDIUM", status = "ACTIVE", parentId = 2))
    add(TodoEntity(id = 113, title = "초안 문단 배치", importance = "MEDIUM", status = "ACTIVE", parentId = 2))
}
