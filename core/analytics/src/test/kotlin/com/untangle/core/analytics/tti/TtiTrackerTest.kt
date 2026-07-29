package com.untangle.core.analytics.tti

import com.google.common.truth.Truth.assertThat
import org.junit.Test

/**
 * [TtiTracker] 의 추적 수명주기 고정 — issue #187.
 *
 * 시계는 주입 seam([TtiTracker] 의 internal 생성자)으로 갈아끼워 **밀리초를 리터럴로** 단언한다
 * (구현의 `now - startedAt` 을 테스트에서 다시 계산하면 아무것도 못 잡는다). 타임아웃은 타이머가
 * 아니라 다음 호출 시점의 sweep 이 회수하므로, "시간을 넘긴 뒤 아무 메서드나 부른다"가 곧 검증
 * 시나리오다.
 */
class TtiTrackerTest {

    private val reported = mutableListOf<TtiSnapshot>()

    private val report = object : TtiReport {
        override fun report(snapshot: TtiSnapshot) {
            reported += snapshot
        }
    }

    /** 테스트가 직접 미는 가짜 단조 시계. */
    private var now = 0L

    private val tracker = TtiTracker(report, { now })

    // ---- 1. 단계 계산 -------------------------------------------------------

    /** atMs=start 기준 경과, deltaMs=직전 단계(없으면 start) 이후 경과. */
    @Test
    fun stages_carryElapsedSinceStartAndSincePreviousStage() {
        tracker.start(TRACE)
        now = 812
        tracker.stage(TtiStage.SESSION_READY)
        now = 4180
        tracker.stage(TtiStage.RESPONSE)
        now = 4231
        tracker.end(TRACE)

        val snapshot = reported.single()
        assertThat(snapshot.trace).isEqualTo(TRACE)
        assertThat(snapshot.outcome).isEqualTo(TtiOutcome.SUCCESS)
        assertThat(snapshot.totalMs).isEqualTo(4231L)
        assertThat(snapshot.stages.map { it.stage })
            .containsExactly(TtiStage.SESSION_READY, TtiStage.RESPONSE)
            .inOrder()
        assertThat(snapshot.stages[0].atMs).isEqualTo(812L)
        assertThat(snapshot.stages[0].deltaMs).isEqualTo(812L)
        assertThat(snapshot.stages[1].atMs).isEqualTo(4180L)
        assertThat(snapshot.stages[1].deltaMs).isEqualTo(3368L)
    }

    /** metadata 는 단계에 그대로 실린다(소비처 태그를 sink 까지 운반). */
    @Test
    fun stageMetadata_ridesAlongOnTheSnapshot() {
        tracker.start(TRACE)
        now = 100
        tracker.stage(TtiStage.RETRY, mapOf("attempt" to "2"))
        tracker.end(TRACE, TtiOutcome.FAILURE)

        val snapshot = reported.single()
        assertThat(snapshot.outcome).isEqualTo(TtiOutcome.FAILURE)
        assertThat(snapshot.stages.single().metadata).containsExactly("attempt", "2")
    }

    // ---- 2. 인자 없는 stage() 귀속 -----------------------------------------

    /** 이름을 생략하면 **가장 최근에 start 된** 추적에 붙는다(중첩 플로우의 안쪽). */
    @Test
    fun anonymousStage_attachesToTheMostRecentlyStartedTrace() {
        tracker.start("outer")
        now = 10
        tracker.start("inner")
        now = 30
        tracker.stage(TtiStage.RESPONSE)

        tracker.end("inner")
        tracker.end("outer")

        val inner = reported.first { it.trace == "inner" }
        val outer = reported.first { it.trace == "outer" }
        assertThat(inner.stages.map { it.stage }).containsExactly(TtiStage.RESPONSE)
        assertThat(inner.stages.single().atMs).isEqualTo(20L)
        assertThat(outer.stages).isEmpty()
    }

    /** 열린 추적이 없으면 조용히 버린다(계측이 호출부를 깨뜨리지 않는다). */
    @Test
    fun anonymousStage_withoutAnyOpenTrace_isNoOp() {
        tracker.stage(TtiStage.RESPONSE)

        assertThat(reported).isEmpty()
    }

    /** 이름을 줘도 그 추적이 열려 있지 않으면 no-op. */
    @Test
    fun namedStage_forUnknownTrace_isNoOp() {
        tracker.start(TRACE)
        tracker.stage("other", TtiStage.RESPONSE)
        tracker.end(TRACE)

        assertThat(reported.single().stages).isEmpty()
    }

    // ---- 3. end() ----------------------------------------------------------

    /** 모르는 추적의 종료는 스냅샷을 만들지 않는다. */
    @Test
    fun end_forUnknownTrace_reportsNothing() {
        tracker.end("never-started")

        assertThat(reported).isEmpty()
    }

    /** 종료된 추적은 사라진다 — 같은 이름으로 다시 end 해도 두 번 보고되지 않는다. */
    @Test
    fun end_twice_reportsOnce() {
        tracker.start(TRACE)
        tracker.end(TRACE)
        tracker.end(TRACE)

        assertThat(reported).hasSize(1)
    }

    // ---- 4. 타임아웃 sweep --------------------------------------------------

    /** 20초에 닿은 추적은 다음 호출의 sweep 이 TIMEOUT 으로 회수하고, 그 뒤엔 남지 않는다. */
    @Test
    fun staleTrace_isReclaimedAsTimeoutExactlyOnce() {
        tracker.start(TRACE)
        now = 20_000
        tracker.stage(TtiStage.RESPONSE)

        val snapshot = reported.single()
        assertThat(snapshot.trace).isEqualTo(TRACE)
        assertThat(snapshot.outcome).isEqualTo(TtiOutcome.TIMEOUT)
        assertThat(snapshot.totalMs).isEqualTo(20_000L)
        assertThat(snapshot.stages).isEmpty()

        now = 30_000
        tracker.end(TRACE)
        tracker.cancelAll()
        assertThat(reported).hasSize(1)
    }

    /** 경계 직전(19_999ms)은 아직 살아 있다 — 회수 기준은 20초 "이상". */
    @Test
    fun traceJustUnderTheTimeout_staysOpen() {
        tracker.start(TRACE)
        now = 19_999
        tracker.stage(TtiStage.RESPONSE)

        assertThat(reported).isEmpty()

        tracker.end(TRACE)
        assertThat(reported.single().outcome).isEqualTo(TtiOutcome.SUCCESS)
    }

    // ---- 5. 중단 -----------------------------------------------------------

    /** cancelAll 은 열린 추적 전부를 BOUNCE 로 닫는다(사용자가 도중에 떠났다). */
    @Test
    fun cancelAll_closesEveryOpenTraceAsBounce() {
        tracker.start("first")
        tracker.start("second")
        now = 500
        tracker.cancelAll()

        assertThat(reported.map { it.trace }).containsExactly("first", "second")
        assertThat(reported.map { it.outcome })
            .containsExactly(TtiOutcome.BOUNCE, TtiOutcome.BOUNCE)
        assertThat(reported.map { it.totalMs }).containsExactly(500L, 500L)

        tracker.cancelAll()
        assertThat(reported).hasSize(2)
    }

    /** 같은 이름으로 다시 start 하면 이전 추적은 BOUNCE 로 닫고 새로 연다. */
    @Test
    fun restartingSameTrace_bouncesThePreviousOne() {
        tracker.start(TRACE)
        now = 300
        tracker.start(TRACE)

        assertThat(reported.single().outcome).isEqualTo(TtiOutcome.BOUNCE)
        assertThat(reported.single().totalMs).isEqualTo(300L)

        now = 900
        tracker.end(TRACE)

        val second = reported.last()
        assertThat(second.outcome).isEqualTo(TtiOutcome.SUCCESS)
        assertThat(second.totalMs).isEqualTo(600L)
    }

    private companion object {
        const val TRACE = "chat:brain_dump"
    }
}
