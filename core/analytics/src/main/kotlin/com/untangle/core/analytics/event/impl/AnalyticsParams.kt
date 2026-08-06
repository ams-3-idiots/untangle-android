package com.untangle.core.analytics.event.impl

/**
 * Normalizes [AnalyticsHelper] input to what GA4 actually accepts on the wire.
 *
 * Firebase carries only String, Long and Double parameter values, and rejects an entire event
 * when a name is malformed or the parameter count is over the cap. Every rule below therefore
 * degrades one parameter rather than losing the event.
 *
 * Kept free of `android.*` so the rules are unit-testable as pure functions; the Bundle write
 * and the logcat mirror live in the implementations.
 */
internal object AnalyticsParams {
    const val MAX_PARAM_COUNT = 25
    const val MAX_NAME_LENGTH = 40
    const val MAX_STRING_VALUE_LENGTH = 100
    const val MAX_USER_PROPERTY_NAME_LENGTH = 24
    const val MAX_USER_PROPERTY_VALUE_LENGTH = 36

    /**
     * Appended to a value the length cap cut. Without a marker two distinct long values collapse
     * into one indistinguishable dimension value in reports.
     */
    private const val TRUNCATION_MARKER = "…"

    /** Stands in for the event name in [normalizeDefaults] warnings; itself a legal name. */
    private const val DEFAULTS_SUBJECT = "default_params"

    private val NAME_PATTERN = Regex("[A-Za-z][A-Za-z0-9_]*")

    /**
     * No exceptions, including GA4's own column names: the SDK rejects any client-supplied name
     * under these prefixes ("Name starts with reserved prefix"). Standard events reach those
     * columns through their documented client-side names — `screen_view` sends `screen_name`,
     * and the SDK writes `firebase_screen`.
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

    /**
     * Default event parameters ride on every event instead of belonging to one, so there is no
     * event name to phrase warnings with. [DEFAULTS_SUBJECT] fills that slot and never reaches
     * the wire.
     */
    fun normalizeDefaults(params: Map<String, Any?>): NormalizedEvent =
        normalize(DEFAULTS_SUBJECT, params)

    /** A null [value] clears the property in Firebase, so it passes through untouched. */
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

    /** Null when the name is legal; otherwise the reason, for a warning line. */
    private fun nameProblem(name: String, maxLength: Int): String? = when {
        name.length > maxLength -> "name over $maxLength chars"
        !NAME_PATTERN.matches(name) -> "name must be alphanumeric/underscore and start with a letter"
        RESERVED_PREFIXES.any { name.startsWith(it) } -> "reserved prefix"
        else -> null
    }
}

/** A value in the three types GA4 stores. */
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

/** Compact `{k=v, k=v}` rendering for the debug logcat mirror. */
internal fun Map<String, AnalyticsValue>.render(): String =
    entries.joinToString(prefix = "{", postfix = "}") { (name, value) ->
        val raw = when (value) {
            is AnalyticsValue.Text -> value.value
            is AnalyticsValue.Num -> value.value
            is AnalyticsValue.Real -> value.value
        }
        "$name=$raw"
    }
