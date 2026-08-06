package com.untangle.core.common.model

import com.google.common.truth.Truth.assertThat
import org.junit.Test

/**
 * [Importance] 회귀 고정 — 로직 없는 값 enum이라 엔트리 집합·순서·이름만 못박는다.
 *
 * [Importance.labelRes]는 여기서 검증하지 않는다: 라이브러리 모듈의 JVM 유닛 테스트는 값이 비어
 * 있는 스텁 `R.jar`를 타서 모든 리소스 id가 `0`이라 세 엔트리가 서로 같아 보인다. 한국어 라벨의
 * 정본은 `res/values/strings.xml`이다.
 */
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
