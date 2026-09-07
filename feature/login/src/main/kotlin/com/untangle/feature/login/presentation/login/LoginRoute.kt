package com.untangle.feature.login.presentation.login

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.untangle.core.common.result.runCatchingCancellable
import com.untangle.core.designsystem.theme.UntangleTheme
import com.untangle.core.ui.TrackScreenViewEvent
import com.untangle.core.ui.component.resolve
import com.untangle.feature.login.R
import kotlinx.coroutines.launch

// 자체 SnackbarHostState — 게이트가 app Scaffold 위라 app 스낵바가 닿지 않는다.
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LoginRoute() {
    // 백스택 목적지가 아니라 app의 screen_view에 잡히지 않는다.
    TrackScreenViewEvent(screenName = "login")

    val viewModel: LoginViewModel = hiltViewModel()
    val state by viewModel.uiState.collectAsStateWithLifecycle()

    val snackbarHostState = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    val clientId = stringResource(R.string.google_web_client_id)

    LaunchedEffect(viewModel) {
        viewModel.sideEffect.collect { effect ->
            when (effect) {
                is LoginContract.SideEffect.ShowMessage ->
                    snackbarHostState.showSnackbar(effect.message.resolve(context))
            }
        }
    }

    Scaffold(
        containerColor = UntangleTheme.colors.background.basic,
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        snackbarHost = {
            SnackbarHost(
                hostState = snackbarHostState,
                modifier = Modifier.navigationBarsPadding(),
            )
        },
    ) { padding ->
        LoginScreen(
            state = state,
            onGuestStartClick = { viewModel.handleIntent(LoginContract.Intent.StartAsGuest) },
            onGoogleSignInClick = {
                scope.launch {
                    // 계정 선택 창을 닫은 것은 `GetCredentialCancellationException`이라 여기서 잡혀
                    // `cancelled`로 분류된다. 코루틴 취소만 전파돼 계측·스낵바 없이 끝난다.
                    runCatchingCancellable { requestGoogleCredential(context.findActivity(), clientId) }
                        .onSuccess { viewModel.handleIntent(LoginContract.Intent.SubmitCredential(it)) }
                        .onFailure {
                            viewModel.handleIntent(
                                LoginContract.Intent.SignInFailed(
                                    reason = it.toGoogleSignInReason(),
                                    message = it.toGoogleSignInMessage(),
                                ),
                            )
                        }
                }
            },
            onTestSignInClick = { viewModel.handleIntent(LoginContract.Intent.TestSignIn) },
            modifier = Modifier.padding(padding),
        )
    }
}

/** Credential Manager는 시스템 UI를 띄우려 Activity [Context]가 필요하다. */
internal tailrec fun Context.findActivity(): Activity = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> error("LoginRoute must be hosted in an Activity context.")
}
