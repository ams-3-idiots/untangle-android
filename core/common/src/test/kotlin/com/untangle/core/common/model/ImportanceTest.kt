package com.untangle.core.common.model

import com.google.common.truth.Truth.assertThat
import org.junit.Test

// labelRes 는 검증하지 않는다 — 라이브러리 JVM 유닛 테스트는 스텁 `R.jar` 를 타서
// 모든 리소스 id 가 0 이라 세 엔트리가 서로 같아 보인다.
class ImportanceTest {

    @Test
    fun entries_areHighMediumLowInOrder() {
        assertThat(Importance.entries)
            .containsExactly(Importance.HIGH, Importance.MEDIUM, Importance.LOW)
            .inOrder()
    }

    @Test
    fun entryNames_areStable() {
        assertThat(Importance.entries.map { it.name })
            .containsExactly("HIGH", "MEDIUM", "LOW")
            .inOrder()
    }
}
