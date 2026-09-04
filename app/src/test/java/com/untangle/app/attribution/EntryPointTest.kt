package com.untangle.app.attribution

import com.google.common.truth.Truth.assertThat
import org.junit.Test

/** 매핑 매트릭스 7행(social·paid_social·Play organic·medium 없음·그 외 medium·비Play organic·malformed)을 그대로 고정한다. */
class EntryPointTest {

    @Test
    fun social_mapsToReferral_andSourcePassesThrough() {
        assertThat(EntryPoint.from("utm_source=threads&utm_medium=social&utm_campaign=bio"))
            .isEqualTo(EntryPoint(medium = "referral", source = "threads"))
    }

    @Test
    fun paidSocial_mapsToPaid() {
        assertThat(EntryPoint.from("utm_source=instagram&utm_medium=paid_social"))
            .isEqualTo(EntryPoint(medium = "paid", source = "instagram"))
    }

    /** referrer 없는 설치에 Play가 주는 기본값. */
    @Test
    fun playOrganic_mapsToStoreOrganic_andKeepsRawSource() {
        assertThat(EntryPoint.from("utm_source=google-play&utm_medium=organic"))
            .isEqualTo(EntryPoint(medium = "store_organic", source = "google-play"))
    }

    @Test
    fun organicFromNonPlaySource_passesThroughOrganic() {
        assertThat(EntryPoint.from("utm_source=bing&utm_medium=organic"))
            .isEqualTo(EntryPoint(medium = "organic", source = "bing"))
    }

    @Test
    fun missingMedium_isUnknown_andSourcePassesThrough() {
        assertThat(EntryPoint.from("utm_source=newsletter"))
            .isEqualTo(EntryPoint(medium = "unknown", source = "newsletter"))
    }

    /** Meta 광고 referrer는 source가 평문이고 content만 암호화다 — `unknown`으로 뭉개지 않는다. */
    @Test
    fun metaReferrer_keepsPlaintextSource_withUnknownMedium() {
        val meta = "utm_source=apps.facebook.com&utm_campaign=fb4a&utm_content=%7B%22app%22%3A123%2C%22t%22%3A1%7D"
        assertThat(EntryPoint.from(meta))
            .isEqualTo(EntryPoint(medium = "unknown", source = "apps.facebook.com"))
    }

    @Test
    fun otherMedium_passesThrough() {
        assertThat(EntryPoint.from("utm_source=mail&utm_medium=email"))
            .isEqualTo(EntryPoint(medium = "email", source = "mail"))
    }

    @Test
    fun nullBlankOrMalformed_isUnknown() {
        assertThat(EntryPoint.from(null)).isEqualTo(EntryPoint.Unknown)
        assertThat(EntryPoint.from("")).isEqualTo(EntryPoint.Unknown)
        assertThat(EntryPoint.from("garbage")).isEqualTo(EntryPoint.Unknown)
        assertThat(EntryPoint.from("=x&utm_medium=")).isEqualTo(EntryPoint.Unknown)
    }

    @Test
    fun propertyNames_areTheSharedContract() {
        assertThat(EntryPoint.PROP_MEDIUM).isEqualTo("entry_medium")
        assertThat(EntryPoint.PROP_SOURCE).isEqualTo("entry_source")
        assertThat(EntryPoint.Unknown).isEqualTo(EntryPoint(medium = "unknown", source = "unknown"))
    }

    /** 마케터의 링크 표기가 대소문자를 섞어도 같은 코호트로 접힌다. */
    @Test
    fun mixedCase_isFoldedToLowercaseBeforeMapping() {
        assertThat(EntryPoint.from("utm_source=Threads&utm_medium=Social"))
            .isEqualTo(EntryPoint(medium = "referral", source = "threads"))
        assertThat(EntryPoint.from("utm_source=Instagram&utm_medium=PAID_SOCIAL"))
            .isEqualTo(EntryPoint(medium = "paid", source = "instagram"))
        assertThat(EntryPoint.from("utm_source=Google-Play&utm_medium=Organic"))
            .isEqualTo(EntryPoint(medium = "store_organic", source = "google-play"))
    }
}
