package com.untangle.core.common.model

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class ImportanceTest {

    @Test
    fun entries_areHighMediumLowInOrder() {
        assertThat(Importance.entries)
            .containsExactly(Importance.HIGH, Importance.MEDIUM, Importance.LOW)
            .inOrder()
    }

    @Test
    fun labels_areKoreanCanonicalStrings() {
        assertThat(Importance.HIGH.label).isEqualTo("높음")
        assertThat(Importance.MEDIUM.label).isEqualTo("중간")
        assertThat(Importance.LOW.label).isEqualTo("낮음")
    }
}
