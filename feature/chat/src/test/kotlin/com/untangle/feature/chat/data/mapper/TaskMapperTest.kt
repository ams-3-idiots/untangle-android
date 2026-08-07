package com.untangle.feature.chat.data.mapper

import com.google.common.truth.Truth.assertThat
import com.untangle.feature.chat.data.remote.dto.toImportanceOrLow
import com.untangle.feature.chat.domain.model.Importance
import com.untangle.feature.chat.domain.model.TaskStatus
import org.junit.Test

/**
 * importance null 폴백 **DIVERGENCE**를 여기서 고정한다 — 저장 컬럼 리더(`fromCode`)는 미지정을
 * MEDIUM으로, AI DTO 리더(`toImportanceOrLow`)는 AI 기본값 LOW로 읽는다. 의도된 불일치라 "폴백을
 * 통일하자"는 변경이 이 단언에 걸린다.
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
