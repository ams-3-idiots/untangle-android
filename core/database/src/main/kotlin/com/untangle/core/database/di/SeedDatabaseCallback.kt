package com.untangle.core.database.di

import androidx.room.RoomDatabase
import androidx.sqlite.db.SupportSQLiteDatabase
import com.untangle.core.database.UntangleDatabase
import com.untangle.core.database.model.TaskEntity
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import java.time.Instant
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import javax.inject.Provider

/**
 * Seeds the sample tasks the very first time the database file is created.
 *
 * `onCreate` fires once — lazily, on the first DB access (a read/write), *after*
 * `build()` has returned. By then the `@Singleton` [UntangleDatabase] is already
 * built and cached by Hilt, so [database]`.get()` returns that same instance. The
 * `Provider` indirection is what breaks the DB → callback → DB construction cycle
 * (a Provider is lazy, so it isn't dereferenced during construction).
 *
 * The insert runs on a background [scope] (IO), so it never blocks the caller that
 * triggered `onCreate`. Because Room is the single source of truth, any observing
 * Flow that opened the DB simply re-emits once the seed rows land. Parents are
 * inserted before their children — the `parent_id` FK is enforced.
 */
internal class SeedDatabaseCallback(
    private val database: Provider<UntangleDatabase>,
    private val scope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.IO),
) : RoomDatabase.Callback() {

    override fun onCreate(db: SupportSQLiteDatabase) {
        super.onCreate(db)
        scope.launch {
            val dao = database.get().taskDao()
            seedTasks().forEach { dao.upsert(it) }
        }
    }
}

/** Now, as the pinned timestamp format: UTC ISO-8601 with milliseconds (24 chars). */
private fun utcNowIsoMillis(): String = TIMESTAMP_FORMAT.format(Instant.now())

private val TIMESTAMP_FORMAT: DateTimeFormatter =
    DateTimeFormatter.ofPattern("yyyy-MM-dd'T'HH:mm:ss.SSS'Z'").withZone(ZoneOffset.UTC)

// Fixed seed UUIDs (same on every install): the demo card icon is derived from the id
// (abs(id.hashCode()) cycling), so ids must be deterministic — never Random UUIDs here.
// Parents take the -0000000000NN band, subtasks the -0000000001NN band.
private const val ID_PORTFOLIO = "a1b2c3d4-0000-4000-8000-000000000001"
private const val ID_COVER_LETTER = "a1b2c3d4-0000-4000-8000-000000000002"
private const val ID_RESUME = "a1b2c3d4-0000-4000-8000-000000000003"
private const val ID_LINKEDIN = "a1b2c3d4-0000-4000-8000-000000000004"
private const val ID_ENGLISH = "a1b2c3d4-0000-4000-8000-000000000005"
private const val ID_CLEAN_ROOM = "a1b2c3d4-0000-4000-8000-000000000006"
private const val ID_EXPENSES = "a1b2c3d4-0000-4000-8000-000000000007"
private const val ID_WEDDING_GIFT = "a1b2c3d4-0000-4000-8000-000000000008"
private const val ID_BOOK_NOTES = "a1b2c3d4-0000-4000-8000-000000000009"
private const val ID_SUB_REFERENCES = "a1b2c3d4-0000-4000-8000-000000000101"
private const val ID_SUB_WIREFRAME = "a1b2c3d4-0000-4000-8000-000000000102"
private const val ID_SUB_CARD_COMPONENT = "a1b2c3d4-0000-4000-8000-000000000103"
private const val ID_SUB_RESPONSIVE = "a1b2c3d4-0000-4000-8000-000000000104"
private const val ID_SUB_COMPANY_RESEARCH = "a1b2c3d4-0000-4000-8000-000000000111"
private const val ID_SUB_KEY_EXPERIENCES = "a1b2c3d4-0000-4000-8000-000000000112"
private const val ID_SUB_DRAFT_LAYOUT = "a1b2c3d4-0000-4000-8000-000000000113"

/**
 * Initial "홈" screen content — DEMO/SAMPLE data only (TEA-295 §5, non-final spec).
 * Not a product default; exists so the home screen exercises real Room data offline.
 *
 * New-schema conventions (issue #95): fixed UUID ids (see the constants above),
 * integer importance (1=높음|2=중간|3=낮음), lowercase status, sibling `sort_order`
 * gap-allocated 1024/2048/3072/… per sibling group (order = the old seed's insertion
 * order). `created_at`/`updated_at` are stamped once at seed time; `edited_at`,
 * `deleted_at`, the due/reminder columns and the source columns stay null (manual-add
 * demo data — in particular `source_excerpt` is null everywhere).
 *
 * Coverage (per spec §1): all 3 importance levels among active parents; two parents
 * with subtasks (distinct progress fractions + a "다음" title); two completed items;
 * one archived item; estimatedMinutes on some. No icon/tint columns (decoration is
 * derived in presentation from id). Parents first — FK-safe insert order.
 */
private fun seedTasks(): List<TaskEntity> {
    val now = utcNowIsoMillis()
    fun task(
        id: String,
        title: String,
        importance: Int,
        status: String,
        sortOrder: Long,
        estimatedMinutes: Int? = null,
        parentId: String? = null,
    ) = TaskEntity(
        id = id,
        title = title,
        importance = importance,
        status = status,
        sortOrder = sortOrder,
        estimatedMinutes = estimatedMinutes,
        parentId = parentId,
        createdAt = now,
        updatedAt = now,
    )

    return buildList {
        // --- Top-level tasks (parentId = null), sort_order = old insertion order ---
        // 높음, with subtasks (progress 2/4, next = "프로젝트 카드 컴포넌트 만들기")
        add(task(ID_PORTFOLIO, "포트폴리오 사이트 리뉴얼하기", importance = 1, status = "active", sortOrder = 1024, estimatedMinutes = 120))
        // 높음, with subtasks (progress 1/3, next = "핵심 경험 3개 뽑기")
        add(task(ID_COVER_LETTER, "자기소개서 초안 쓰기", importance = 1, status = "active", sortOrder = 2048, estimatedMinutes = 45))
        // 중간, no subtasks
        add(task(ID_RESUME, "이력서에 최신 경력 추가하기", importance = 2, status = "active", sortOrder = 3072, estimatedMinutes = 30))
        // 중간, no subtasks, no estimate
        add(task(ID_LINKEDIN, "링크드인 프로필 정리하기", importance = 2, status = "active", sortOrder = 4096))
        // 낮음
        add(task(ID_ENGLISH, "영어 회화 30분 — 짧게라도", importance = 3, status = "active", sortOrder = 5120, estimatedMinutes = 30))
        // 낮음, no estimate
        add(task(ID_CLEAN_ROOM, "방 정리해야지", importance = 3, status = "active", sortOrder = 6144))
        // Completed (완료 섹션) — 2건
        add(task(ID_EXPENSES, "이번 주 지출 정리하기", importance = 2, status = "done", sortOrder = 7168))
        add(task(ID_WEDDING_GIFT, "수연이 결혼식 축의금 보내기", importance = 3, status = "done", sortOrder = 8192, estimatedMinutes = 10))
        // Archived (보관함 섹션) — 1건
        add(task(ID_BOOK_NOTES, "읽다 만 책 챕터 정리", importance = 3, status = "archived", sortOrder = 9216))

        // --- Subtasks of 포트폴리오 (progress 2/4) ---
        add(task(ID_SUB_REFERENCES, "레퍼런스 사이트 3개 수집", importance = 2, status = "done", sortOrder = 1024, parentId = ID_PORTFOLIO))
        add(task(ID_SUB_WIREFRAME, "메인 페이지 와이어프레임", importance = 2, status = "done", sortOrder = 2048, parentId = ID_PORTFOLIO))
        add(task(ID_SUB_CARD_COMPONENT, "프로젝트 카드 컴포넌트 만들기", importance = 2, status = "active", sortOrder = 3072, parentId = ID_PORTFOLIO))
        add(task(ID_SUB_RESPONSIVE, "반응형 레이아웃 점검", importance = 2, status = "active", sortOrder = 4096, parentId = ID_PORTFOLIO))

        // --- Subtasks of 자기소개서 (progress 1/3) ---
        add(task(ID_SUB_COMPANY_RESEARCH, "지원 회사 3곳 가치관 조사", importance = 2, status = "done", sortOrder = 1024, parentId = ID_COVER_LETTER))
        add(task(ID_SUB_KEY_EXPERIENCES, "핵심 경험 3개 뽑기", importance = 2, status = "active", sortOrder = 2048, parentId = ID_COVER_LETTER))
        add(task(ID_SUB_DRAFT_LAYOUT, "초안 문단 배치", importance = 2, status = "active", sortOrder = 3072, parentId = ID_COVER_LETTER))
    }
}
