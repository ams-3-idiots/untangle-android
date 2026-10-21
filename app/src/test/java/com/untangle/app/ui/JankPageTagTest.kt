package com.untangle.app.ui

import android.app.Application
import android.os.Bundle
import android.widget.FrameLayout
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.unit.dp
import androidx.metrics.performance.JankStats
import androidx.metrics.performance.PerformanceMetricsState
import androidx.metrics.performance.StateInfo
import com.google.common.truth.Truth.assertThat
import com.untangle.core.ui.TrackPageJank
import com.untangle.core.ui.jank.JankReport
import com.untangle.core.ui.jank.JankReporter
import com.untangle.core.ui.jank.LocalJankReporter
import io.mockk.mockk
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.LooperMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28], application = Application::class)
@LooperMode(LooperMode.Mode.PAUSED)
class JankPageTagTest {
    @get:Rule val compose = createEmptyComposeRule()

    @Test
    fun closingChat_restoresUnderlyingPageWithoutReenteringIt() {
        val controller = Robolectric.buildActivity(PageTagActivity::class.java).setup().visible()
        val activity = controller.get()
        try {
            compose.waitForIdle()
            assertThat(activity.pageTags()).containsExactly("Home")
            compose.runOnIdle { activity.showChat = true }
            compose.waitForIdle()
            assertThat(activity.pageTags()).containsExactly("Chat")
            compose.runOnIdle { activity.showChat = false }
            compose.waitForIdle()
            assertThat(activity.pageTags()).containsExactly("Home")
        } finally {
            controller.pause().stop().destroy()
        }
    }

    @Test
    fun disposingUnderlyingPage_keepsChatTagUntilChatCloses() {
        val controller = Robolectric.buildActivity(PageTagActivity::class.java).setup().visible()
        val activity = controller.get()
        try {
            compose.runOnIdle { activity.showChat = true }
            compose.waitForIdle()
            compose.runOnIdle { activity.showHome = false }
            compose.waitForIdle()
            assertThat(activity.pageTags()).containsExactly("Chat")
            compose.runOnIdle { activity.showChat = false }
            compose.waitForIdle()
            assertThat(activity.pageTags()).isEmpty()
        } finally {
            controller.pause().stop().destroy()
        }
    }

    @Test
    fun closingLastPage_removesPageTag() {
        val controller = Robolectric.buildActivity(PageTagActivity::class.java).setup().visible()
        val activity = controller.get()
        try {
            compose.waitForIdle()
            compose.runOnIdle { activity.showHome = false }
            compose.waitForIdle()
            assertThat(activity.pageTags()).isEmpty()
        } finally {
            controller.pause().stop().destroy()
        }
    }

    class PageTagActivity : ComponentActivity() {
        var showHome by mutableStateOf(true)
        var showChat by mutableStateOf(false)
        private lateinit var jankStats: JankStats
        private val reporter = JankReporter(mockk<JankReport>(relaxed = true))

        override fun onCreate(savedInstanceState: Bundle?) {
            super.onCreate(savedInstanceState)
            setContentView(FrameLayout(this))
            jankStats = JankStats.createAndTrack(window) { }
            setContent {
                CompositionLocalProvider(LocalJankReporter provides reporter) {
                    if (showHome) TrackPageJank("Home")
                    if (showChat) TrackPageJank("Chat")
                    Box(Modifier.size(10.dp))
                }
            }
        }

        fun pageTags(): List<String> {
            val metrics = checkNotNull(PerformanceMetricsState.getHolderForHierarchy(window.decorView).state)
            val states = mutableListOf<StateInfo>()
            val now = System.nanoTime()
            // Metrics는 현재 프레임의 상태 태그를 읽는 공개 API를 제공하지 않는다.
            val read = PerformanceMetricsState::class.java.declaredMethods.single {
                it.name.startsWith("getIntervalStates")
            }
            read.isAccessible = true
            read.invoke(metrics, now, now + 1, states)
            return states.filter { it.key == "page" }.map { it.value }
        }

        override fun onDestroy() {
            jankStats.isTrackingEnabled = false
            super.onDestroy()
        }
    }
}
