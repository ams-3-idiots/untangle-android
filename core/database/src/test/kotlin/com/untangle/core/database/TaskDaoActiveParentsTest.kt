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

// `@Config(sdk = [34])`: Robolectric 4.14.1 supports SDK <= 35 while `compileSdk` is 37 —
// booting the default fails.
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class TaskDaoActiveParentsTest {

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
    fun observeActiveParents_dropsDoneArchivedDeletedAndChildRows() = runTest {
        seed(
            task(id = "active", sortOrder = 1024),
            task(id = "done", status = "done", sortOrder = 2048),
            task(id = "archived", status = "archived", sortOrder = 3072),
            task(id = "deleted", deletedAt = T1, sortOrder = 4096),
            task(id = "child", parentId = "active", sortOrder = 5120),
        )

        assertThat(dao.observeActiveParents(DAY).first().map { it.id }).containsExactly("active")
    }

    @Test
    fun observeActiveParents_splitsRowsByAssignedDay() = runTest {
        seed(
            task(id = "today", plannedFor = DAY, sortOrder = 1024),
            task(id = "yesterday", plannedFor = DAY_PREV, sortOrder = 2048),
            task(id = "tomorrow", plannedFor = DAY_NEXT, sortOrder = 3072),
            task(id = "unassigned", plannedFor = null, sortOrder = 4096),
        )

        assertThat(dao.observeActiveParents(DAY).first().map { it.id }).containsExactly("today")
        assertThat(dao.observeActiveParents(DAY_PREV).first().map { it.id }).containsExactly("yesterday")
    }

    @Test
    fun observeActiveParents_ordersByImportanceNullLastThenSortOrder_likeTheHomeActiveBlock() = runTest {
        seed(
            task(id = "iNull", importance = null, sortOrder = 1024),
            task(id = "i3", importance = 3, sortOrder = 1024),
            task(id = "i2b", importance = 2, sortOrder = 2048),
            task(id = "i2a", importance = 2, sortOrder = 1024),
            task(id = "i1", importance = 1, sortOrder = 1024),
            // 같은 모양의 행을 홈이 읽는 날짜 없는 쪽에도 한 벌 더 둔다.
            task(id = "h-iNull", importance = null, plannedFor = null, sortOrder = 1024),
            task(id = "h-i3", importance = 3, plannedFor = null, sortOrder = 1024),
            task(id = "h-i2b", importance = 2, plannedFor = null, sortOrder = 2048),
            task(id = "h-i2a", importance = 2, plannedFor = null, sortOrder = 1024),
            task(id = "h-i1", importance = 1, plannedFor = null, sortOrder = 1024),
        )

        val order = dao.observeActiveParents(DAY).first().map { it.id }

        assertThat(order).containsExactly("i1", "i2a", "i2b", "i3", "iNull").inOrder()
        // 홈과 근거가 갈리면 같은 할 일이 앱과 위젯에서 다른 자리에 놓인다.
        assertThat(dao.observeHome(TODAY_START).first().map { it.id.removePrefix("h-") })
            .isEqualTo(order)
    }

    @Test
    fun observeActiveParents_ordersByStartTimeFirst_withTimelessRowsLast() = runTest {
        seed(
            task(id = "none-i1", importance = 1),
            task(id = "t1500", plannedTime = "15:00", importance = 1),
            task(id = "t0900-i3", plannedTime = "09:00", importance = 3),
            task(id = "t0900-i1", plannedTime = "09:00", importance = 1),
            task(id = "t1030", plannedTime = "10:30", importance = 2),
        )

        assertThat(dao.observeActiveParents(DAY).first().map { it.id })
            .containsExactly("t0900-i1", "t0900-i3", "t1030", "t1500", "none-i1").inOrder()
    }

    @Test
    fun observeActiveParents_isNotCapped_soItsLengthIsTheRemainingCount() = runTest {
        // 상한을 두면 그 길이를 개수로 읽는 소비자의 헤더 숫자가 상한에서 멈춘다.
        val many = (1..40).map { task(id = "t$it", sortOrder = it * 1024L) }
        seed(*many.toTypedArray())

        assertThat(dao.observeActiveParents(DAY).first()).hasSize(40)
    }

    @Test
    fun observeActiveParents_returnsNothing_whenNoRowMatches() = runTest {
        seed(task(id = "done", status = "done"))

        assertThat(dao.observeActiveParents(DAY).first()).isEmpty()
    }

    @Test
    fun observeActiveParentsWithSubtasks_keepsTheParentOrder_andAppendsLiveChildrenOfThoseParents() = runTest {
        seed(
            task(id = "none", importance = 1),
            task(id = "t1500", plannedTime = "15:00"),
            task(id = "t0900", plannedTime = "09:00"),
            task(id = "done", status = "done", plannedTime = "08:00"),
            task(id = "tomorrow", plannedFor = DAY_NEXT, plannedTime = "08:00"),
            // 자식은 날짜·상태와 관계없이 부모를 따라 실린다. 지운 자식과 다른 날 부모의 자식은 빠진다.
            task(id = "c-active", parentId = "t0900", plannedFor = null),
            task(id = "c-done", parentId = "t0900", status = "done", plannedFor = null),
            task(id = "c-deleted", parentId = "t0900", deletedAt = T1),
            task(id = "c-of-done", parentId = "done"),
            task(id = "c-of-tomorrow", parentId = "tomorrow"),
        )

        val rows = dao.observeActiveParentsWithSubtasks(DAY).first()

        // 부모 순서가 오늘 위젯의 읽기와 갈리면 두 위젯이 같은 할 일을 다른 순서로 보인다.
        assertThat(rows.filter { it.parentId == null }.map { it.id })
            .isEqualTo(dao.observeActiveParents(DAY).first().map { it.id })
        assertThat(rows.takeLast(2).map { it.id }).containsExactly("c-active", "c-done")
        assertThat(rows).hasSize(5)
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
        plannedTime: String? = null,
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
        plannedTime = plannedTime,
    )

    private companion object {
        const val T0 = "2026-01-01T00:00:00.000Z"
        const val T1 = "2026-06-01T12:00:00.000Z"

        // 날짜 필터는 정확 일치라 `planned_for IS NULL` 로 둔 행은 통째로 사라진다 — 픽스처 기본값이
        // 없으면 단언들이 vacuous green 이 된다.
        const val DAY = "2026-06-01"
        const val DAY_PREV = "2026-05-31"
        const val DAY_NEXT = "2026-06-02"
        const val TODAY_START = "2026-06-10T00:00:00.000Z"
    }
}

