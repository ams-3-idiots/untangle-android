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
 * Initial "오늘" screen content (DESIGN-SPEC §2). Insertion order = ascending `id`,
 * which is the tie-breaker within each priority bucket in `observeAll`.
 * `priority` values are [com.untangle.core.model.Priority] enum names.
 */
private val SEED_TODOS: List<TodoEntity> = listOf(
    TodoEntity(title = "포트폴리오 사이트 리뉴얼하기", priority = "P1", done = false),
    TodoEntity(title = "이력서에 최신 경력 추가하기", priority = "P2", done = true),
    TodoEntity(title = "자기소개서 초안 쓰기", priority = "P2", done = false),
    TodoEntity(title = "링크드인 프로필 정리하기", priority = "P3", done = false),
    TodoEntity(title = "수연이 결혼식 축의금 보내기", priority = "P3", done = false),
    TodoEntity(title = "영어 회화 30분 — 짧게라도", priority = "P4", done = false),
    TodoEntity(title = "방 정리해야지", priority = "P4", done = false),
)
