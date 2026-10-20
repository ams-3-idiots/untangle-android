package com.untangle.feature.splash

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import com.untangle.feature.splash.presentation.SplashContract
import com.untangle.feature.splash.presentation.SplashScreen
import com.untangle.feature.splash.presentation.SplashViewModel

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
