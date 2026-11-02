package com.untangle.core.database

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.untangle.core.database.dao.TaskDao
import com.untangle.core.database.model.TaskEntity
import org.junit.After
import org.junit.Before

/**
 * `TaskDao` 테스트의 공통 픽스처. 테스트 파일은 쿼리 가족별로 나뉜다 — 새 테스트는 그 쿼리를 다루는
 * 파일에 넣고, 어느 가족도 아니면 파일을 새로 만든다.
 *
 * 하위 클래스는 `@RunWith(RobolectricTestRunner::class)` 와 `@Config(sdk = [34])` 를 직접 단다 —
 * Robolectric 4.14.1 은 SDK <= 35 만 지원하는데 `compileSdk` 는 37 이라 기본값으로는 부팅이 실패한다.
 */
internal abstract class TaskDaoTestBase {

    protected lateinit var db: UntangleDatabase
    protected lateinit var dao: TaskDao

    @Before
    fun setUpDatabase() {
        db = Room.inMemoryDatabaseBuilder(
            ApplicationProvider.getApplicationContext<Context>(),
            UntangleDatabase::class.java,
        ).allowMainThreadQueries().build()
        dao = db.taskDao()
    }

    @After
    fun tearDownDatabase() {
        db.close()
    }

    companion object {
        const val T0 = "2026-01-01T00:00:00.000Z"
        const val T1 = "2026-06-01T12:00:00.000Z"
        const val E1 = "2026-06-02T09:30:00.000Z"
        const val E0 = "2026-02-02T02:02:02.000Z"

        // 날짜 기반 읽기는 `=`·`<` 비교라 `planned_for IS NULL` 로 둔 행이 통째로 사라진다 — 픽스처 기본값
        // [DAY] 가 없으면 그 단언들이 vacuous green 이 된다. `observeInbox` 만 반대로 날짜 없는 행을
        // 읽으므로 그 테스트는 `plannedFor = null` 을 명시한다.
        const val DAY = "2026-06-01"
        const val TODAY = "2026-06-10"
        const val DAY_PREV = "2026-06-09"
        const val DAY_OLD = "2026-06-05"
        const val DAY_FUTURE = "2026-06-11"

        // `observeInbox` 의 done 하한 — 테스트는 UTC 기준이라 [TODAY] 의 0시가 곧 하한이다.
        const val TODAY_START = "2026-06-10T00:00:00.000Z"
        const val NEXT_DAY_START = "2026-06-11T00:00:00.000Z"
        const val TODAY_DONE_AT = "2026-06-10T09:00:00.000Z"
    }

    protected fun task(
        id: String,
        title: String = "task-$id",
        memo: String? = null,
        importance: Int? = null,
        estimatedMinutes: Int? = null,
        sourceExcerpt: String? = null,
        status: String = "active",
        parentId: String? = null,
        plannedFor: String? = DAY,
        sortOrder: Long = 1024,
        editedAt: String? = null,
        createdAt: String = T0,
        updatedAt: String = T0,
        deletedAt: String? = null,
        remindAt: String? = null,
        focusedSeconds: Int = 0,
        completedAt: String? = null,
        plannedTime: String? = null,
    ) = TaskEntity(
        id = id,
        title = title,
        memo = memo,
        importance = importance,
        estimatedMinutes = estimatedMinutes,
        sourceExcerpt = sourceExcerpt,
        status = status,
        parentId = parentId,
        plannedFor = plannedFor,
        sortOrder = sortOrder,
        editedAt = editedAt,
        createdAt = createdAt,
        updatedAt = updatedAt,
        deletedAt = deletedAt,
        remindAt = remindAt,
        focusedSeconds = focusedSeconds,
        completedAt = completedAt,
        plannedTime = plannedTime,
    )

    private var eventCount = 0

    protected fun newEventId(): String = "event-${++eventCount}"

    /** 자기참조 FK 때문에 부모가 자식보다 먼저 와야 한다. */
    protected suspend fun seed(vararg tasks: TaskEntity) = tasks.forEach { dao.upsert(it) }

    /**
     * 물리 행을 DAO 를 우회해 직접 읽는다 — 모든 DAO 읽기가 소프트 삭제 행을 가리므로
     * "이 삭제된 행은 건드려지지 않았다"는 [TaskDao.getTask] 로 표현할 수 없다(어느 쪽이든 null).
     */
    protected fun rawColumn(id: String, column: String): String? =
        db.query("SELECT $column FROM tasks WHERE id = ?", arrayOf<Any?>(id)).use { cursor ->
            if (cursor.moveToFirst()) cursor.getString(0) else null
        }
}
