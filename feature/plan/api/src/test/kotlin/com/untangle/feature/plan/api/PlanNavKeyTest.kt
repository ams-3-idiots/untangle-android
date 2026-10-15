package com.untangle.feature.plan.api

import com.google.common.truth.Truth.assertThat
import com.untangle.core.deeplink.Source
import kotlinx.serialization.json.Json
import org.junit.Test

class PlanNavKeyTest {

    @Test
    fun planNavKeyRequest_survivesSerialization_andOlderPlanNavKeyRestoresWithoutRequest() {
        val route = PlanNavKey(PlanRequest.OpenTask(taskId = "task", id = "a"))

        val restored = Json.decodeFromString<PlanNavKey>(Json.encodeToString(route))
        val older = Json.decodeFromString(PlanNavKey.serializer(), "{}")

        assertThat(restored).isEqualTo(route)
        assertThat(older).isEqualTo(PlanNavKey(null))
    }

    @Test
    fun planRequestOrigin_survivesSerialization_andOlderRequestRestoresWithoutIt() {
        val routes = listOf(
            PlanNavKey(PlanRequest.OpenTask("t1", "r1", isSample = true, source = Source.Reminder("rid:1"))),
            PlanNavKey(PlanRequest.ShowToday("r2", source = Source.Widget(3))),
            PlanNavKey(PlanRequest.AddToday("r3")),
            PlanNavKey(PlanRequest.ShowDay("2026-10-16", "r4")),
        )

        val restored = routes.map { Json.decodeFromString<PlanNavKey>(Json.encodeToString(it)) }
        val older = Json.decodeFromString<PlanNavKey>(
            """{"request":{"type":"com.untangle.feature.plan.api.PlanRequest.OpenTask","taskId":"t1","id":"r1"}}""",
        )

        assertThat(restored).isEqualTo(routes)
        assertThat(older).isEqualTo(PlanNavKey(PlanRequest.OpenTask("t1", "r1", isSample = false, source = null)))
    }
}
