package com.untangle.feature.notification

import android.app.NotificationManager
import android.content.Context
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.pm.PackageInfoCompat
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.ProcessLifecycleOwner
import com.google.firebase.messaging.FirebaseMessaging
import com.untangle.core.analytics.crash.api.CrashReporter
import com.untangle.core.auth.AuthState
import com.untangle.core.auth.TokenManager
import com.untangle.core.common.result.runCatchingCancellable
import com.untangle.core.common.time.appLocale
import com.untangle.core.datastore.settings.SettingsPreferencesDataSource
import com.untangle.core.network.BuildConfig
import com.untangle.core.network.error.HttpResponseException
import com.untangle.feature.notification.data.local.NotificationDataStore
import com.untangle.feature.notification.data.remote.datasource.NotificationInstallationRemoteDataSource
import com.untangle.feature.notification.data.remote.datasource.NotificationAccountRemoteDataSource
import com.untangle.feature.notification.data.remote.datasource.PROBLEM_STALE_OBSERVATION
import com.untangle.feature.notification.data.remote.datasource.errorCode
import com.untangle.feature.notification.data.remote.dto.InstallationRequestDto
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await
import java.net.URI
import java.time.Instant
import java.util.TimeZone
import java.util.concurrent.atomic.AtomicBoolean
import javax.inject.Inject
import javax.inject.Singleton

private val ENVIRONMENT = if (URI(BuildConfig.BASE_URL).host.orEmpty().startsWith("dev-")) "dev" else "prod"

private const val MAX_FIELD_LENGTH = 40

@Singleton
class PushRegistration @Inject internal constructor(
    @ApplicationContext private val context: Context,
    private val tokenManager: TokenManager,
    private val store: NotificationDataStore,
    private val remote: NotificationInstallationRemoteDataSource,
    private val accountRemote: NotificationAccountRemoteDataSource,
    private val settingsPreferences: SettingsPreferencesDataSource,
    private val pushNotifier: PushNotifier,
    private val crashReporter: CrashReporter,
) {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val started = AtomicBoolean(false)
    // FCM 새 토큰과 전면 진입이 올린다 — 전면 진입마다 다시 보내 OS 권한·채널·빌드 변경을 따로 감지하지 않는다.
    private val sendRequests = MutableStateFlow(0)
    private val _registrations = MutableStateFlow(0)

    /** 설치 등록 PUT이 성공할 때마다 오른다 — 등록 전에 거절된 engagement batch를 다시 보내는 신호다. */
    internal val registrations: StateFlow<Int> = _registrations.asStateFlow()

    fun start() {
        if (!started.compareAndSet(false, true)) return
        ProcessLifecycleOwner.get().lifecycle.addObserver(
            object : DefaultLifecycleObserver {
                override fun onStart(owner: LifecycleOwner) {
                    sendRequests.update { it + 1 }
                }
            },
        )
        scope.launch {
            tokenManager.authState.first { it != AuthState.Loading }
            combine(tokenManager.userId, settingsPreferences.pushEnabled, sendRequests) { userId, consent, _ ->
                userId to (consent == true)
            }
                .collect { (userId, notificationsEnabled) ->
                    runCatchingCancellable {
                        val owner = store.tokenOwner()
                        if (owner != null && owner != userId) {
                            // 토큰 삭제보다 먼저 — 삭제가 실패해도 앞 계정의 알림은 트레이에서 사라져야 한다.
                            pushNotifier.cancelAll()
                            deleteFcmToken()
                        }
                        if (userId != null) {
                            runCatchingCancellable { sendProfile(userId) }.onFailure(crashReporter::recordException)
                            sendPushToken(userId, notificationsEnabled)
                        }
                    }.onFailure(crashReporter::recordException)
                }
        }
    }

    // 계정마다 한 번 — 실패하면 다음 방출이 다시 보낸다.
    private suspend fun sendProfile(accountId: String) {
        if (store.profileOwner() == accountId) return
        accountRemote.putTimeZone(accountId, TimeZone.getDefault().id)
        accountRemote.putLocale(accountId, context.appLocale().stripExtensions().toLanguageTag().take(MAX_FIELD_LENGTH))
        store.setProfileOwner(accountId)
    }

    internal fun onNewToken() {
        sendRequests.update { it + 1 }
    }

    private suspend fun sendPushToken(accountId: String, notificationsEnabled: Boolean) {
        val token = runCatchingCancellable { FirebaseMessaging.getInstance().token.await() }
            .getOrElse { error ->
                crashReporter.recordException(error)
                return
            }
        store.setTokenOwner(accountId)
        val installationId = store.installationId()
        try {
            remote.putInstallation(installationId, accountId, installationRequest(token, notificationsEnabled))
        } catch (error: HttpResponseException) {
            if (error.errorCode() != PROBLEM_STALE_OBSERVATION) throw error
            remote.putInstallation(installationId, accountId, installationRequest(token, notificationsEnabled))
        }
        _registrations.update { it + 1 }
    }

    private fun installationRequest(token: String?, notificationsEnabled: Boolean): InstallationRequestDto {
        val manager = NotificationManagerCompat.from(context)
        val info = context.packageManager.getPackageInfo(context.packageName, 0)
        val permitted = manager.areNotificationsEnabled()
        return InstallationRequestDto(
            platform = "android",
            environment = ENVIRONMENT,
            buildNumber = PackageInfoCompat.getLongVersionCode(info).toString(),
            fcmToken = token,
            notificationsEnabled = notificationsEnabled,
            permission = if (permitted) "authorized" else "denied",
            channelEnabled = permitted &&
                manager.getNotificationChannel(PUSH_CHANNEL_ID)?.importance != NotificationManager.IMPORTANCE_NONE,
            observedAt = Instant.now().toString(),
        )
    }

    private suspend fun deleteFcmToken() {
        FirebaseMessaging.getInstance().deleteToken().await()
        store.clear()
    }
}
