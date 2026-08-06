package com.untangle.feature.login.presentation.component

import com.google.common.truth.Truth.assertThat
import org.junit.Test

/**
 * 고지 문장의 링크 구간 계산 회귀 고정. 링크를 붙일 자리를 **치환된 문장에서 되찾는** 구조라
 * 문구·번역이 바뀌면 조용히 어긋날 수 있고, 어긋났을 때 크래시가 아니라 평문으로 degrade하는 것이
 * 이 함수의 계약이다(법적 고지가 아예 사라지는 편이 링크 없는 고지보다 나쁘다).
 *
 * 실제 리소스를 쓰지 않는다 — 라이브러리 유닛 테스트에서 `R.string.*`은 전부 `0`이라 문구를
 * 구분하지 못한다. 대신 리소스가 치환해 만드는 문장을 그대로 흉내 낸 리터럴로 검증한다.
 */
class LegalConsentNoticeTest {

    @Test
    fun `range selects exactly the label`() {
        val range = legalLinkRange(SENTENCE, TERMS)!!

        assertThat(SENTENCE.substring(range.first, range.last + 1)).isEqualTo(TERMS)
    }

    @Test
    fun `each label is found independently`() {
        val terms = legalLinkRange(SENTENCE, TERMS)!!
        val privacy = legalLinkRange(SENTENCE, PRIVACY)!!

        assertThat(SENTENCE.substring(privacy.first, privacy.last + 1)).isEqualTo(PRIVACY)
        // 구간이 겹치면 두 링크가 같은 글자를 물어 클릭 대상이 뒤섞인다.
        assertThat(terms.last).isLessThan(privacy.first)
    }

    /** 번역이 인자 순서를 뒤집어도 각 라벨을 독립으로 찾으므로 그대로 성립한다. */
    @Test
    fun `order of the labels in the sentence does not matter`() {
        val swapped = "By continuing you agree to the $PRIVACY and the $TERMS."

        val terms = legalLinkRange(swapped, TERMS)!!
        val privacy = legalLinkRange(swapped, PRIVACY)!!

        assertThat(swapped.substring(terms.first, terms.last + 1)).isEqualTo(TERMS)
        assertThat(privacy.last).isLessThan(terms.first)
    }

    /** degrade 경로 — 문구 개정으로 라벨이 문장에서 사라진 경우. */
    @Test
    fun `missing label yields null instead of throwing`() {
        assertThat(legalLinkRange(SENTENCE, "존재하지 않는 라벨")).isNull()
    }

    @Test
    fun `empty label yields null`() {
        assertThat(legalLinkRange(SENTENCE, "")).isNull()
    }

    private companion object {
        const val TERMS = "서비스 이용약관"
        const val PRIVACY = "개인정보 처리방침"
        // 한글은 식별자 문자라 `$PRIVACY에`는 `PRIVACY에`라는 이름으로 읽힌다 — 중괄호가 필수다.
        const val SENTENCE = "진행함으로써 만 14세 이상임을 확인하고, $TERMS 및 ${PRIVACY}에 동의하게 됩니다."
    }
}
