package com.untangle.core.analytics.event.impl

import com.google.common.truth.Truth.assertThat
import org.junit.Test

/**
 * Pins the GA4 wire rules. Every case here is a rule that, if broken, makes Firebase discard a
 * parameter or a whole event — failures that are invisible until DebugView is inspected by hand.
 */
class AnalyticsParamsTest {

    @Test
    fun `empty params produce no entries and no warnings`() {
        val result = AnalyticsParams.normalize("task_created", emptyMap())

        assertThat(result.params).isEmpty()
        assertThat(result.warnings).isEmpty()
    }

    @Test
    fun `strings pass through untouched`() {
        val result = AnalyticsParams.normalize("task_created", mapOf("source" to "manual"))

        assertThat(result.params).containsExactly("source", AnalyticsValue.Text("manual"))
        assertThat(result.warnings).isEmpty()
    }

    @Test
    fun `booleans become true or false strings`() {
        val result = AnalyticsParams.normalize(
            "task_created",
            mapOf("onboarding" to true, "is_split" to false),
        )

        assertThat(result.params).containsExactly(
            "onboarding", AnalyticsValue.Text("true"),
            "is_split", AnalyticsValue.Text("false"),
        )
        assertThat(result.warnings).isEmpty()
    }

    @Test
    fun `whole numbers widen to long`() {
        val result = AnalyticsParams.normalize(
            "task_created",
            mapOf(
                "int" to 42,
                "long" to 42L,
                "short" to 42.toShort(),
                "byte" to 42.toByte(),
            ),
        )

        assertThat(result.params.values).containsExactly(
            AnalyticsValue.Num(42L),
            AnalyticsValue.Num(42L),
            AnalyticsValue.Num(42L),
            AnalyticsValue.Num(42L),
        )
    }

    @Test
    fun `fractional numbers widen to double`() {
        val result = AnalyticsParams.normalize(
            "split_rate",
            mapOf("float" to 1.5f, "double" to 2.5),
        )

        assertThat(result.params).containsExactly(
            "float", AnalyticsValue.Real(1.5),
            "double", AnalyticsValue.Real(2.5),
        )
    }

    @Test
    fun `null values are omitted without a warning`() {
        val result = AnalyticsParams.normalize(
            "task_created",
            mapOf("parent_id" to null, "task_id" to "abc"),
        )

        assertThat(result.params.keys).containsExactly("task_id")
        assertThat(result.warnings).isEmpty()
    }

    @Test
    fun `unsupported types are dropped with a warning naming the param`() {
        val result = AnalyticsParams.normalize(
            "task_created",
            mapOf("when" to java.util.Date(0), "task_id" to "abc"),
        )

        assertThat(result.params.keys).containsExactly("task_id")
        assertThat(result.warnings).hasSize(1)
        assertThat(result.warnings.single()).contains("'when'")
    }

    @Test
    fun `string values at the cap are untouched`() {
        val exactly100 = "a".repeat(AnalyticsParams.MAX_STRING_VALUE_LENGTH)

        val result = AnalyticsParams.normalize("login_failed", mapOf("reason" to exactly100))

        assertThat(result.params).containsExactly("reason", AnalyticsValue.Text(exactly100))
        assertThat(result.warnings).isEmpty()
    }

    @Test
    fun `over-long string values are truncated to the cap and marked`() {
        val tooLong = "a".repeat(150)

        val result = AnalyticsParams.normalize("login_failed", mapOf("reason" to tooLong))

        val value = (result.params.getValue("reason") as AnalyticsValue.Text).value
        assertThat(value).hasLength(AnalyticsParams.MAX_STRING_VALUE_LENGTH)
        assertThat(value).endsWith("…")
        assertThat(result.warnings).hasSize(1)
    }

    @Test
    fun `params past the cap are dropped in insertion order`() {
        val params = (1..30).associate { "p$it" to it }

        val result = AnalyticsParams.normalize("task_created", params)

        assertThat(result.params).hasSize(AnalyticsParams.MAX_PARAM_COUNT)
        assertThat(result.params.keys.first()).isEqualTo("p1")
        assertThat(result.params.keys.last()).isEqualTo("p25")
        assertThat(result.warnings.single()).contains("5 param(s)")
    }

    @Test
    fun `illegal param names are dropped so the event survives`() {
        val result = AnalyticsParams.normalize(
            "task_created",
            mapOf(
                "1leading_digit" to "x",
                "has-hyphen" to "x",
                "ga_reserved" to "x",
                "n".repeat(AnalyticsParams.MAX_NAME_LENGTH + 1) to "x",
                "task_id" to "abc",
            ),
        )

        assertThat(result.params.keys).containsExactly("task_id")
        assertThat(result.warnings).hasSize(4)
    }

    @Test
    fun `standard screen params use their client-side names`() {
        val result = AnalyticsParams.normalize(
            "screen_view",
            mapOf("screen_name" to "home", "screen_class" to "home"),
        )

        assertThat(result.params.keys).containsExactly("screen_name", "screen_class")
        assertThat(result.warnings).isEmpty()
    }

    @Test
    fun `GA4 column names are dropped — the SDK rejects them from the client`() {
        val result = AnalyticsParams.normalize(
            "screen_view",
            mapOf("firebase_screen" to "TodoRoute"),
        )

        assertThat(result.params).isEmpty()
        assertThat(result.warnings.single()).contains("reserved prefix")
    }

    @Test
    fun `an illegal event name warns but still carries its params`() {
        val result = AnalyticsParams.normalize("firebase_task_created", mapOf("task_id" to "abc"))

        assertThat(result.params.keys).containsExactly("task_id")
        assertThat(result.warnings.single()).contains("event name")
    }

    @Test
    fun `user property values use the tighter 36-char cap`() {
        val result = AnalyticsParams.normalizeUserProperty("signup_day", "d".repeat(40))

        assertThat(result.value).hasLength(AnalyticsParams.MAX_USER_PROPERTY_VALUE_LENGTH)
        assertThat(result.warnings).hasSize(1)
    }

    /**
     * `truncate` returns early at `length <= max`, and a UUID is exactly the cap — the user id
     * property would otherwise arrive mangled while the truncating tests above still passed.
     */
    @Test
    fun `a 36-char user property value is not truncated`() {
        val uuid = "0123abcd-4567-89ef-0123-456789abcdef"
        assertThat(uuid).hasLength(AnalyticsParams.MAX_USER_PROPERTY_VALUE_LENGTH)

        val result = AnalyticsParams.normalizeUserProperty("user_uuid", uuid)

        assertThat(result.value).isEqualTo(uuid)
        assertThat(result.warnings).isEmpty()
    }

    @Test
    fun `a null user property value passes through as the clear signal`() {
        val result = AnalyticsParams.normalizeUserProperty("signup_day", null)

        assertThat(result.value).isNull()
        assertThat(result.warnings).isEmpty()
    }

    /**
     * `traffic_type` rides on every internal-build event and is what the GA4 data filter matches.
     * A name rule dropping it would silently stop internal traffic from being separable.
     */
    @Test
    fun `traffic_type survives normalization as a default param`() {
        val result = AnalyticsParams.normalizeDefaults(mapOf("traffic_type" to "internal"))

        assertThat(result.params).containsExactly("traffic_type", AnalyticsValue.Text("internal"))
        assertThat(result.warnings).isEmpty()
    }

    /** release sends no default params at all — an empty set clears whatever was there. */
    @Test
    fun `empty default params normalize to an empty set`() {
        val result = AnalyticsParams.normalizeDefaults(emptyMap())

        assertThat(result.params).isEmpty()
        assertThat(result.warnings).isEmpty()
    }

    @Test
    fun `render shows the normalized payload`() {
        val result = AnalyticsParams.normalize(
            "task_created",
            mapOf("source" to "manual", "title_length" to 12, "onboarding" to false),
        )

        assertThat(result.params.render())
            .isEqualTo("{source=manual, title_length=12, onboarding=false}")
    }
}
