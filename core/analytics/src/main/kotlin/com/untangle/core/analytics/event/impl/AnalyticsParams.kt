package com.untangle.core.analytics.event.impl

/**
 * Firebase는 String/Long/Double 값만 싣고, 이름이 잘못되거나 파라미터 수가 상한을 넘으면 **이벤트
 * 전체**를 거부한다. 아래 규칙이 전부 파라미터 하나만 버리는 이유다.
 *
 * `android.*`를 쓰지 않아야 규칙이 순수 함수로 테스트된다 — Bundle 쓰기와 logcat 미러는 구현 쪽.
 */
internal object AnalyticsParams {
    const val MAX_PARAM_COUNT = 25
    const val MAX_NAME_LENGTH = 40
    const val MAX_STRING_VALUE_LENGTH = 100
    const val MAX_USER_PROPERTY_NAME_LENGTH = 24
    const val MAX_USER_PROPERTY_VALUE_LENGTH = 36

    /** 없으면 서로 다른 긴 값 둘이 리포트에서 구분 불가능한 하나의 측정기준 값으로 합쳐진다. */
    private const val TRUNCATION_MARKER = "…"

    /** 이벤트 이름이 없는 기본 파라미터 경고문의 주어 자리. 그 자체로 적법한 이름이다. */
    private const val DEFAULTS_SUBJECT = "default_params"

    private val NAME_PATTERN = Regex("[A-Za-z][A-Za-z0-9_]*")

    /**
     * GA4 자기 컬럼 이름을 포함해 **예외 없음** — 이 접두사를 단 클라이언트 이름은 SDK가 거부한다.
     * 표준 이벤트는 문서화된 클라이언트 이름으로 그 컬럼에 닿는다(`screen_view`는 `screen_name`을
     * 보내고 `firebase_screen`은 SDK가 만든다).
     */
    private val RESERVED_PREFIXES = listOf("firebase_", "google_", "ga_")

    fun normalize(type: String, params: Map<String, Any?>): NormalizedEvent {
        val warnings = mutableListOf<String>()
        nameProblem(type, MAX_NAME_LENGTH)?.let { warnings += "event name '$type': $it" }

        val accepted = LinkedHashMap<String, AnalyticsValue>(params.size)
        var overflow = 0
        for ((name, raw) in params) {
            if (raw == null) continue
            val problem = nameProblem(name, MAX_NAME_LENGTH)
            if (problem != null) {
                warnings += "$type: dropped param '$name' — $problem"
                continue
            }
            if (accepted.size >= MAX_PARAM_COUNT) {
                overflow++
                continue
            }
            accepted[name] = convert(raw, name, type, warnings) ?: continue
        }
        if (overflow > 0) {
            warnings += "$type: dropped $overflow param(s) past the $MAX_PARAM_COUNT-param cap"
        }
        return NormalizedEvent(type, accepted, warnings)
    }

    fun normalizeDefaults(params: Map<String, Any?>): NormalizedEvent =
        normalize(DEFAULTS_SUBJECT, params)

    fun normalizeUserProperty(name: String, value: String?): NormalizedProperty {
        val warnings = mutableListOf<String>()
        nameProblem(name, MAX_USER_PROPERTY_NAME_LENGTH)?.let {
            warnings += "user property '$name': $it"
        }
        val truncated = value?.let {
            truncate(it, MAX_USER_PROPERTY_VALUE_LENGTH, "user property '$name'", warnings)
        }
        return NormalizedProperty(name, truncated, warnings)
    }

    private fun convert(
        raw: Any,
        name: String,
        type: String,
        warnings: MutableList<String>,
    ): AnalyticsValue? = when (raw) {
        is String -> AnalyticsValue.Text(
            truncate(raw, MAX_STRING_VALUE_LENGTH, "$type param '$name'", warnings),
        )
        is Boolean -> AnalyticsValue.Text(raw.toString())
        is Int, is Long, is Short, is Byte -> AnalyticsValue.Num((raw as Number).toLong())
        is Float, is Double -> AnalyticsValue.Real((raw as Number).toDouble())
        else -> {
            warnings += "$type: dropped param '$name' — unsupported type ${raw::class.java.name}"
            null
        }
    }

    private fun truncate(
        value: String,
        max: Int,
        subject: String,
        warnings: MutableList<String>,
    ): String {
        if (value.length <= max) return value
        warnings += "$subject: truncated ${value.length} chars to $max"
        return value.take(max - TRUNCATION_MARKER.length) + TRUNCATION_MARKER
    }

    private fun nameProblem(name: String, maxLength: Int): String? = when {
        name.length > maxLength -> "name over $maxLength chars"
        !NAME_PATTERN.matches(name) -> "name must be alphanumeric/underscore and start with a letter"
        RESERVED_PREFIXES.any { name.startsWith(it) } -> "reserved prefix"
        else -> null
    }
}

/** GA4가 저장하는 세 타입. */
internal sealed interface AnalyticsValue {
    data class Text(val value: String) : AnalyticsValue

    data class Num(val value: Long) : AnalyticsValue

    data class Real(val value: Double) : AnalyticsValue
}

internal data class NormalizedEvent(
    val type: String,
    val params: Map<String, AnalyticsValue>,
    val warnings: List<String>,
)

internal data class NormalizedProperty(
    val name: String,
    val value: String?,
    val warnings: List<String>,
)

internal fun Map<String, AnalyticsValue>.render(): String =
    entries.joinToString(prefix = "{", postfix = "}") { (name, value) ->
        val raw = when (value) {
            is AnalyticsValue.Text -> value.value
            is AnalyticsValue.Num -> value.value
            is AnalyticsValue.Real -> value.value
        }
        "$name=$raw"
    }
