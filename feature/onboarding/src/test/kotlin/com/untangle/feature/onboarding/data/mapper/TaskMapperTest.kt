package com.untangle.feature.onboarding.data.mapper

import com.google.common.truth.Truth.assertThat
import com.untangle.feature.onboarding.domain.model.TaskStatus
import org.junit.Test

class TaskMapperTest {

    @Test
    fun `TaskStatus toCode maps each status to the canonical lowercase string`() {
        assertThat(TaskStatus.ACTIVE.toCode()).isEqualTo("active")
        assertThat(TaskStatus.DONE.toCode()).isEqualTo("done")
        assertThat(TaskStatus.ARCHIVED.toCode()).isEqualTo("archived")
    }
}
