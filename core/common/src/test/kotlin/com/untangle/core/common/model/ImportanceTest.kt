package com.untangle.core.common.model

import com.google.common.truth.Truth.assertThat
import org.junit.Test

/**
 * [Importance] 회귀 고정 — 로직 없는 값 enum이라 엔트리 집합·순서·한국어 [Importance.label] 만 못박는다.
 */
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
