package com.untangle.core.common.model

import com.google.common.truth.Truth.assertThat
import org.junit.Test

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
