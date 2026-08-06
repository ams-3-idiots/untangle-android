package com.untangle.feature.login.presentation.component

import com.google.common.truth.Truth.assertThat
import org.junit.Test

/**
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

    @Test
    fun `order of the labels in the sentence does not matter`() {
        val swapped = "By continuing you agree to the $PRIVACY and the $TERMS."

        val terms = legalLinkRange(swapped, TERMS)!!
        val privacy = legalLinkRange(swapped, PRIVACY)!!

        assertThat(swapped.substring(terms.first, terms.last + 1)).isEqualTo(TERMS)
        assertThat(privacy.last).isLessThan(terms.first)
    }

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
