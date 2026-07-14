package com.untangle.core.common.model

import com.google.common.truth.Truth.assertThat
import org.junit.Test

/**
 * [TaskStatus] 회귀 고정 — 엔트리 개수·이름·순서를 못박는다(값·로직 없는 순수 enum).
 */
class TaskStatusTest {

    @Test
    fun entries_areActiveDoneArchivedInOrder() {
        assertThat(TaskStatus.entries)
            .containsExactly(TaskStatus.ACTIVE, TaskStatus.DONE, TaskStatus.ARCHIVED)
            .inOrder()
    }

    @Test
    fun hasExactlyThreeEntries() {
        assertThat(TaskStatus.entries).hasSize(3)
    }

    @Test
    fun entryNames_areStable() {
        assertThat(TaskStatus.entries.map { it.name })
            .containsExactly("ACTIVE", "DONE", "ARCHIVED")
            .inOrder()
    }
}
