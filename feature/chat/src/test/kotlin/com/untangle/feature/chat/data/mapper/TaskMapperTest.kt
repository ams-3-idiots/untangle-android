package com.untangle.feature.chat.data.mapper

import com.google.common.truth.Truth.assertThat
import com.untangle.core.common.model.Importance
import com.untangle.core.common.model.TaskStatus
import com.untangle.feature.chat.data.remote.dto.toImportanceOrLow
import org.junit.Test

/**
 * Tier 1 — the `data/mapper/TaskMapper.kt` ACL (domain ↔ `tasks` column codes, mock-free).
 *
 * IMPORTANT — importance null-fallback DIVERGENCE (verified against source, both fixed as-is):
 *  - `Int?.fromCode()`         (TaskMapper.kt):        1→HIGH, 3→LOW, and **2 · null · unknown → MEDIUM**
 *  - `Int?.toImportanceOrLow()`(ChatDtoMappers.kt):    1→HIGH, 2→MEDIUM, 3→LOW, and **null · unknown → LOW**
 * They intentionally disagree on the null/unknown code: the persisted-column reader (`fromCode`) treats
 * 미지정 as MEDIUM, while the AI-DTO reader (`toImportanceOrLow`) uses the AI default LOW (#108). Both are
 * asserted here so a future "unify the fallback" change is caught.
 */
class TaskMapperTest {

    @Test
    fun `TaskStatus toCode maps each status to the canonical lowercase string`() {
        assertThat(TaskStatus.ACTIVE.toCode()).isEqualTo("active")
        assertThat(TaskStatus.DONE.toCode()).isEqualTo("done")
        assertThat(TaskStatus.ARCHIVED.toCode()).isEqualTo("archived")
    }

    @Test
    fun `Importance toCode maps each level to its integer code`() {
        assertThat(Importance.HIGH.toCode()).isEqualTo(1)
        assertThat(Importance.MEDIUM.toCode()).isEqualTo(2)
        assertThat(Importance.LOW.toCode()).isEqualTo(3)
    }

    @Test
    fun `fromCode maps 1 and 3 exactly and falls back to MEDIUM for 2, null and unknown`() {
        assertThat(1.fromCode()).isEqualTo(Importance.HIGH)
        assertThat(3.fromCode()).isEqualTo(Importance.LOW)
        assertThat(2.fromCode()).isEqualTo(Importance.MEDIUM)
        assertThat(null.fromCode()).isEqualTo(Importance.MEDIUM)
        assertThat(99.fromCode()).isEqualTo(Importance.MEDIUM)
    }

    @Test
    fun `DIVERGENCE - fromCode maps null to MEDIUM while toImportanceOrLow maps null to LOW`() {
        // DIVERGENCE: fromCode null→MEDIUM vs toImportanceOrLow null→LOW (both current behavior).
        assertThat(null.fromCode()).isEqualTo(Importance.MEDIUM)
        assertThat(null.toImportanceOrLow()).isEqualTo(Importance.LOW)
    }
}
