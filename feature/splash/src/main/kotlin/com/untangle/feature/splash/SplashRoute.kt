package com.untangle.feature.splash

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.navigation3.runtime.EntryProviderScope
import androidx.navigation3.runtime.NavKey
import com.untangle.feature.splash.presentation.SplashContract
import com.untangle.feature.splash.presentation.SplashScreen
import com.untangle.feature.splash.presentation.SplashViewModel
import com.untangle.core.navigation.key.SplashRoute as SplashNavKey

@Composable
fun SplashRoute(
    onNavigateToApp: () -> Unit,
    onNavigateToLogin: () -> Unit,
) {
    val viewModel: SplashViewModel = hiltViewModel()

    LaunchedEffect(viewModel) {
        viewModel.sideEffect.collect { effect ->
            when (effect) {
                SplashContract.SideEffect.NavigateToApp -> onNavigateToApp()
                SplashContract.SideEffect.NavigateToLogin -> onNavigateToLogin()
            }
        }
    }

    SplashScreen()
}

fun EntryProviderScope<NavKey>.splashEntry(
    onNavigateToApp: () -> Unit,
    onNavigateToLogin: () -> Unit,
) {
    entry<SplashNavKey> {
        SplashRoute(
            onNavigateToApp = onNavigateToApp,
            onNavigateToLogin = onNavigateToLogin,
        )
    }
}
