package com.untangle.core.database

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.google.common.truth.Truth.assertThat
import com.untangle.core.database.dao.TaskDao
import com.untangle.core.database.model.TaskEntity
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

// `@Config(sdk = [34])`: Robolectric 4.14.1 supports SDK <= 35 while `compileSdk` is 36 —
// booting the default fails.
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class TaskDaoWidgetReadTest {

    private lateinit var db: UntangleDatabase
    private lateinit var dao: TaskDao

    @Before
    fun setUp() {
        db = Room.inMemoryDatabaseBuilder(
            ApplicationProvider.getApplicationContext<Context>(),
            UntangleDatabase::class.java,
        ).allowMainThreadQueries().build()
        dao = db.taskDao()
    }

    @After
    fun tearDown() {
        db.close()
    }

    @Test
    fun observeWidgetTasks_loadsEveryRow_whenCountIsWithinTheLimit() = runTest {
        seed(
            task(id = "a", sortOrder = 1024),
            task(id = "b", sortOrder = 2048),
            task(id = "c", sortOrder = 3072),
        )

        val rows = dao.observeWidgetTasks(DAY, limit = 5).first()

        assertThat(rows.map { it.id }).containsExactly("a", "b", "c").inOrder()
        assertThat(rows.first().remainingCount).isEqualTo(3)
    }

    @Test
    fun observeWidgetTasks_takesTheLeadingRowsOnly_whenCountExceedsTheLimit() = runTest {
        seed(
            task(id = "a", sortOrder = 1024),
            task(id = "b", sortOrder = 2048),
            task(id = "c", sortOrder = 3072),
            task(id = "d", sortOrder = 4096),
        )

        assertThat(dao.observeWidgetTasks(DAY, limit = 2).first().map { it.id })
            .containsExactly("a", "b")
            .inOrder()
    }

    @Test
    fun observeWidgetTasks_countsEveryMatchingRow_evenWhenTheListIsTruncated() = runTest {
        seed(
            task(id = "a", sortOrder = 1024),
            task(id = "b", sortOrder = 2048),
            task(id = "c", sortOrder = 3072),
            task(id = "d", sortOrder = 4096),
        )

        val rows = dao.observeWidgetTasks(DAY, limit = 2).first()

        // 목록 길이를 개수로 쓰면 헤더 숫자가 읽기 상한에서 멈춘다.
        assertThat(rows).hasSize(2)
        assertThat(rows.map { it.remainingCount }).containsExactly(4, 4)
    }

    @Test
    fun observeWidgetTasks_dropsDoneArchivedDeletedAndChildRows() = runTest {
        seed(
            task(id = "active", sortOrder = 1024),
            task(id = "done", status = "done", sortOrder = 2048),
            task(id = "archived", status = "archived", sortOrder = 3072),
            task(id = "deleted", deletedAt = T1, sortOrder = 4096),
            task(id = "child", parentId = "active", sortOrder = 5120),
        )

        val rows = dao.observeWidgetTasks(DAY, limit = 10).first()

        assertThat(rows.map { it.id }).containsExactly("active")
        assertThat(rows.single().remainingCount).isEqualTo(1)
    }

    @Test
    fun observeWidgetTasks_splitsRowsByAssignedDay() = runTest {
        seed(
            task(id = "today", plannedFor = DAY, sortOrder = 1024),
            task(id = "yesterday", plannedFor = DAY_PREV, sortOrder = 2048),
            task(id = "tomorrow", plannedFor = DAY_NEXT, sortOrder = 3072),
            task(id = "unassigned", plannedFor = null, sortOrder = 4096),
        )

        assertThat(dao.observeWidgetTasks(DAY, limit = 10).first().map { it.id })
            .containsExactly("today")
        assertThat(dao.observeWidgetTasks(DAY_PREV, limit = 10).first().map { it.id })
            .containsExactly("yesterday")
    }

    @Test
    fun observeWidgetTasks_ordersByImportanceNullLastThenSortOrder_likeTheHomeActiveBlock() = runTest {
        seed(
            task(id = "iNull", importance = null, sortOrder = 1024),
            task(id = "i3", importance = 3, sortOrder = 1024),
            task(id = "i2b", importance = 2, sortOrder = 2048),
            task(id = "i2a", importance = 2, sortOrder = 1024),
            task(id = "i1", importance = 1, sortOrder = 1024),
        )

        val widgetOrder = dao.observeWidgetTasks(DAY, limit = 10).first().map { it.id }

        assertThat(widgetOrder).containsExactly("i1", "i2a", "i2b", "i3", "iNull").inOrder()
        // 홈과 근거가 갈리면 같은 할 일이 앱과 위젯에서 다른 자리에 놓인다.
        assertThat(widgetOrder).isEqualTo(dao.observeHome(DAY).first().map { it.id })
    }

    @Test
    fun observeWidgetTasks_carriesTitleAndReminderOnly() = runTest {
        seed(task(id = "a", title = "아침 챙겨 먹기", remindAt = E1))

        val row = dao.observeWidgetTasks(DAY, limit = 10).first().single()

        assertThat(row.title).isEqualTo("아침 챙겨 먹기")
        assertThat(row.remindAt).isEqualTo(E1)
    }

    @Test
    fun observeWidgetTasks_returnsNothing_whenNoRowMatches() = runTest {
        seed(task(id = "done", status = "done"))

        assertThat(dao.observeWidgetTasks(DAY, limit = 10).first()).isEmpty()
    }

    private suspend fun seed(vararg tasks: TaskEntity) = tasks.forEach { dao.upsert(it) }

    private fun task(
        id: String,
        title: String = "task-$id",
        importance: Int? = null,
        status: String = "active",
        parentId: String? = null,
        plannedFor: String? = DAY,
        sortOrder: Long = 1024,
        deletedAt: String? = null,
        remindAt: String? = null,
    ) = TaskEntity(
        id = id,
        title = title,
        importance = importance,
        status = status,
        parentId = parentId,
        plannedFor = plannedFor,
        sortOrder = sortOrder,
        createdAt = T0,
        updatedAt = T0,
        deletedAt = deletedAt,
        remindAt = remindAt,
    )

    private companion object {
        const val T0 = "2026-01-01T00:00:00.000Z"
        const val T1 = "2026-06-01T12:00:00.000Z"
        const val E1 = "2026-06-01T00:00:00.000Z"

        // 날짜 필터는 정확 일치라 `planned_for IS NULL` 로 둔 행은 통째로 사라진다 — 픽스처 기본값이
        // 없으면 단언들이 vacuous green 이 된다.
        const val DAY = "2026-06-01"
        const val DAY_PREV = "2026-05-31"
        const val DAY_NEXT = "2026-06-02"
    }
}
