package com.untangle.core.common.ui

import com.google.common.truth.Truth.assertThat
import org.junit.Test

/**
 * [UiText] 회귀 고정 — 값 비교가 되는 동등성이 이 seam의 계약이다. ViewModel이 방출한 문구를
 * 테스트가 `assertThat(effect).isEqualTo(ShowMessage(uiText(id, arg)))`로 못박기 때문에,
 * 인자를 배열로 담아 동등성이 참조 비교로 무너지면 그 단언이 조용히 실패한다.
 *
 * 리소스 id는 임의의 정수를 쓴다 — 실제 `R.string.*`은 라이브러리 유닛 테스트에서 전부 `0`이라
 * 서로 다른 문구를 구분하지 못한다.
 */
class UiTextTest {

    @Test
    fun res_withSameIdAndArgs_areEqual() {
        assertThat(uiText(1, "a", 2)).isEqualTo(uiText(1, "a", 2))
    }

    @Test
    fun res_withDifferentArgs_areNotEqual() {
        assertThat(uiText(1, "a")).isNotEqualTo(uiText(1, "b"))
    }

    @Test
    fun res_withDifferentIds_areNotEqual() {
        assertThat(uiText(1)).isNotEqualTo(uiText(2))
    }

    @Test
    fun factory_copiesVarargsInOrder() {
        assertThat(uiText(1, "a", 2, true).args).containsExactly("a", 2, true).inOrder()
    }

    @Test
    fun factory_withoutArgs_yieldsEmptyArgs() {
        assertThat(uiText(1).args).isEmpty()
        assertThat(uiText(1)).isEqualTo(UiText.Res(1))
    }

    @Test
    fun raw_isComparedByValue() {
        assertThat(UiText.Raw("보관함으로 옮겼어요")).isEqualTo(UiText.Raw("보관함으로 옮겼어요"))
        assertThat(UiText.Raw("a")).isNotEqualTo(UiText.Raw("b"))
    }
}
