package com.untangle.feature.splash

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.navigation3.runtime.EntryProviderScope
import androidx.navigation3.runtime.NavKey
import com.untangle.core.ui.TrackScreenViewEvent
import com.untangle.feature.splash.presentation.SplashContract
import com.untangle.feature.splash.presentation.SplashScreen
import com.untangle.feature.splash.presentation.SplashViewModel
import com.untangle.core.navigation.key.SplashRoute as SplashNavKey

@Composable
fun SplashRoute(
    onSessionAvailable: () -> Unit,
    onSessionUnavailable: () -> Unit,
) {
    val viewModel: SplashViewModel = hiltViewModel()
    TrackScreenViewEvent(screenName = "splash")

    LaunchedEffect(viewModel) {
        viewModel.sideEffect.collect { effect ->
            when (effect) {
                SplashContract.SideEffect.SessionAvailable -> onSessionAvailable()
                SplashContract.SideEffect.SessionUnavailable -> onSessionUnavailable()
            }
        }
    }

    SplashScreen()
}

fun EntryProviderScope<NavKey>.splashEntry(
    onSessionAvailable: () -> Unit,
    onSessionUnavailable: () -> Unit,
) {
    entry<SplashNavKey> {
        SplashRoute(
            onSessionAvailable = onSessionAvailable,
            onSessionUnavailable = onSessionUnavailable,
        )
    }
}
