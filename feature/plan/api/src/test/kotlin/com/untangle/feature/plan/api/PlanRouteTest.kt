package com.untangle.feature.plan.api

import com.google.common.truth.Truth.assertThat
import com.untangle.core.deeplink.Source
import kotlinx.serialization.json.Json
import org.junit.Test

class PlanRouteTest {

    @Test
    fun planRouteRequest_survivesSerialization_andOlderPlanRouteRestoresWithoutRequest() {
        val route = PlanRoute(PlanRequest.OpenTask(taskId = "task", id = "a"))

        val restored = Json.decodeFromString<PlanRoute>(Json.encodeToString(route))
        val older = Json.decodeFromString(PlanRoute.serializer(), "{}")

        assertThat(restored).isEqualTo(route)
        assertThat(older).isEqualTo(PlanRoute(null))
    }

    @Test
    fun planRequestOrigin_survivesSerialization_andOlderRequestRestoresWithoutIt() {
        val routes = listOf(
            PlanRoute(PlanRequest.OpenTask("t1", "r1", isSample = true, source = Source.Reminder("rid:1"))),
            PlanRoute(PlanRequest.ShowToday("r2", source = Source.Widget(3))),
            PlanRoute(PlanRequest.AddToday("r3")),
            PlanRoute(PlanRequest.ShowDay("2026-10-16", "r4")),
        )

        val restored = routes.map { Json.decodeFromString<PlanRoute>(Json.encodeToString(it)) }
        val older = Json.decodeFromString<PlanRoute>(
            """{"request":{"type":"com.untangle.feature.plan.api.PlanRequest.OpenTask","taskId":"t1","id":"r1"}}""",
        )

        assertThat(restored).isEqualTo(routes)
        assertThat(older).isEqualTo(PlanRoute(PlanRequest.OpenTask("t1", "r1", isSample = false, source = null)))
    }
}
