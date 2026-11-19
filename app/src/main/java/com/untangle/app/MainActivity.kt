package com.untangle.app

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Surface
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.testTagsAsResourceId
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.metrics.performance.JankStats
import com.untangle.app.ui.UntangleApp
import com.untangle.core.analytics.event.api.AnalyticsHelper
import com.untangle.core.analytics.replay.api.SessionRecorder
import com.untangle.core.deeplink.EntryLinkHandler
import com.untangle.core.designsystem.theme.UntangleTheme
import com.untangle.core.ui.LocalAnalyticsHelper
import com.untangle.core.ui.LocalSessionRecorder
import com.untangle.core.ui.jank.JankReporter
import com.untangle.core.ui.jank.LocalJankReporter
import com.untangle.sync.CalendarSyncManager
import dagger.hilt.android.AndroidEntryPoint
import javax.inject.Inject

@AndroidEntryPoint
class MainActivity : ComponentActivity() {

    @Inject
    lateinit var lazyStats: dagger.Lazy<JankStats>

    @Inject
    lateinit var jankReporter: JankReporter

    @Inject
    lateinit var analyticsHelper: AnalyticsHelper

    @Inject
    lateinit var sessionRecorder: SessionRecorder

    @Inject
    lateinit var entryLinkHandlers: Set<@JvmSuppressWildcards EntryLinkHandler>

    @Inject
    lateinit var calendarSyncManager: CalendarSyncManager

    @OptIn(ExperimentalComposeUiApi::class)
    private val viewModel: MainActivityViewModel by viewModels()

    private var isAppReady by mutableStateOf(false)

    override fun onCreate(savedInstanceState: Bundle?) {
        val splashScreen = installSplashScreen()
        super.onCreate(savedInstanceState)
        splashScreen.setKeepOnScreenCondition { !isAppReady }
        enableEdgeToEdge()

        sessionRecorder.start()

        if (savedInstanceState == null) handleEntryIntent(intent)
        setContent {
            CompositionLocalProvider(
                LocalJankReporter provides jankReporter,
                LocalAnalyticsHelper provides analyticsHelper,
                LocalSessionRecorder provides sessionRecorder,
            ) {
                UntangleTheme {
                    Surface(
                        modifier = Modifier
                            .fillMaxSize()
                            .semantics { testTagsAsResourceId = true },
                        color = UntangleTheme.colors.background.gray,
                    ) {
                        val authState by viewModel.authState.collectAsStateWithLifecycle()
                        val pendingDeepLink by viewModel.pendingDeepLink.collectAsStateWithLifecycle()
                        UntangleApp(
                            authState = authState,
                            isStartupComplete = isAppReady,
                            onReady = { isAppReady = true },
                            entryLinkHandlers = entryLinkHandlers,
                            pendingDeepLink = pendingDeepLink,
                            onPendingDeepLinkTaken = viewModel::consumePendingDeepLink,
                            onCalendarPermissionGranted = calendarSyncManager::refreshAfterPermissionGrant,
                        )
                    }
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)

        setIntent(intent)
        handleEntryIntent(intent)
    }

    override fun onResume() {
        super.onResume()
        lazyStats.get().isTrackingEnabled = true
    }

    override fun onPause() {
        super.onPause()
        lazyStats.get().isTrackingEnabled = false
    }

    override fun onStop() {
        super.onStop()
        jankReporter.onAppBackground()
    }

    private fun handleEntryIntent(intent: Intent?) {
        val data = intent?.data ?: return
        if (entryLinkHandlers.none { it.match(data) != null }) return
        viewModel.replacePendingDeepLink(data.toString())
    }
}
