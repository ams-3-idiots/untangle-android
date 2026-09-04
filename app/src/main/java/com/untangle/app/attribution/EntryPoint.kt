package com.untangle.app.attribution

import java.net.URLDecoder
import java.util.Locale

/**
 * 스토어 referrer를 분류 체계(referral·paid·store_organic·unknown + passthrough)로 접는다. 표 밖의 값은 버리지 않고 그대로 통과시킨다 —
 * 새 채널을 열 때 앱을 재배포하지 않기 위해서다. 길이 절단은 `AnalyticsParams`가 한다.
 */
internal data class EntryPoint(val medium: String, val source: String) {

    companion object {
        /** iOS와 바이트 단위로 같아야 한다 — 같은 GA4 속성에서 한 축으로 조회한다. */
        const val PROP_MEDIUM = "entry_medium"
        const val PROP_SOURCE = "entry_source"
        const val UNKNOWN = "unknown"
        val Unknown = EntryPoint(medium = UNKNOWN, source = UNKNOWN)

        fun from(referrer: String?): EntryPoint {
            val params = parseQuery(referrer)
            // 링크 표기 규칙이 소문자이고, 대소문자만 다른 값이 별개 코호트로 갈리면 안 된다 — 매핑 전에 접는다.
            val utmSource = params["utm_source"]?.lowercase(Locale.ROOT)
            val utmMedium = params["utm_medium"]?.lowercase(Locale.ROOT)
            val medium = when (utmMedium) {
                null -> UNKNOWN
                "social" -> "referral"
                "paid_social" -> "paid"
                // Play가 referrer 없는 설치에 주는 기본값만 스토어 직접 설치로 본다.
                "organic" -> if (utmSource == "google-play") "store_organic" else utmMedium
                else -> utmMedium
            }
            return EntryPoint(medium = medium, source = utmSource ?: UNKNOWN)
        }

        /** 빈 키·빈 값은 없는 것으로 본다. 값은 한 번 더 디코딩한다(링크가 값을 이중 인코딩한 경우). */
        private fun parseQuery(query: String?): Map<String, String> {
            if (query.isNullOrBlank()) return emptyMap()
            return query.split('&').mapNotNull { pair ->
                val separator = pair.indexOf('=')
                if (separator <= 0) return@mapNotNull null
                val value = decode(pair.substring(separator + 1))
                if (value.isBlank()) null else pair.substring(0, separator) to value
            }.toMap()
        }

        private fun decode(raw: String): String = try {
            URLDecoder.decode(raw, "UTF-8")
        } catch (ignored: IllegalArgumentException) {
            raw
        }
    }
}
