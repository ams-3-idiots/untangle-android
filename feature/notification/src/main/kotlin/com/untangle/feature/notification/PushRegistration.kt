package com.untangle.feature.notification

import android.app.NotificationManager
import android.content.Context
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.pm.PackageInfoCompat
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
import com.untangle.feature.notification.data.remote.datasource.NotificationPreferenceRemoteDataSource
import com.untangle.feature.notification.data.remote.datasource.PROBLEM_STALE_OBSERVATION
import com.untangle.feature.notification.data.remote.datasource.errorCode
import com.untangle.feature.notification.data.remote.dto.InstallationRequestDto
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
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

// 이 설치가 받을 수 있는 서버 푸시 종류 — 서버는 여기 없는 종류를 이 설치에 보내지 않는다.
private val CAPABILITIES = listOf("personal_notice_v1")

private const val MAX_FIELD_LENGTH = 40

@Singleton
class PushRegistration @Inject internal constructor(
    @ApplicationContext private val context: Context,
    private val tokenManager: TokenManager,
    private val store: NotificationDataStore,
    private val remote: NotificationInstallationRemoteDataSource,
    private val preferenceRemote: NotificationPreferenceRemoteDataSource,
    private val settingsPreferences: SettingsPreferencesDataSource,
    private val pushNotifier: PushNotifier,
    private val crashReporter: CrashReporter,
) {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val started = AtomicBoolean(false)
    private val fcmTokenRefreshCount = MutableStateFlow(0)

    fun start() {
        if (!started.compareAndSet(false, true)) return
        scope.launch {
            tokenManager.authState.first { it != AuthState.Loading }
            combine(tokenManager.userId, fcmTokenRefreshCount) { userId, _ -> userId }
                .collect { userId ->
                    runCatchingCancellable {
                        val owner = store.tokenOwner()
                        if (owner != null && owner != userId) {
                            // 토큰 삭제보다 먼저 — 삭제가 실패해도 앞 계정의 알림은 트레이에서 사라져야 한다.
                            pushNotifier.cancelAll()
                            deleteFcmToken()
                        }
                        if (userId != null) sendPushToken(userId)
                    }.onFailure(crashReporter::recordException)
                }
        }
        scope.launch {
            tokenManager.authState.first { it != AuthState.Loading }
            combine(tokenManager.userId, settingsPreferences.marketingConsent, ::Pair)
                .collect { (userId, consent) ->
                    if (userId == null || consent == null) return@collect
                    runCatchingCancellable { syncReengagement(userId, consent) }
                        .onFailure(crashReporter::recordException)
                }
        }
    }

    // 서버 기본값이 ON이라 묻기 전(null)에는 보내지 않고, 답한 뒤에는 콜드스타트마다 서버를 답에 맞춘다.
    private suspend fun syncReengagement(accountId: String, consent: Boolean) {
        val current = preferenceRemote.getPreference(accountId)
        if (current.reengagementEnabled == consent) return
        val revision = checkNotNull(current.revision) { "notification-preferences revision missing" }
        preferenceRemote.patchPreference(accountId, revision, consent)
    }

    internal fun onNewToken() {
        fcmTokenRefreshCount.update { it + 1 }
    }

    private suspend fun sendPushToken(accountId: String) {
        val token = runCatchingCancellable { FirebaseMessaging.getInstance().token.await() }
            .getOrElse { error ->
                crashReporter.recordException(error)
                return
            }
        store.setTokenOwner(accountId)
        val installationId = store.installationId()
        try {
            remote.putInstallation(installationId, accountId, installationRequest(token))
        } catch (error: HttpResponseException) {
            if (error.errorCode() != PROBLEM_STALE_OBSERVATION) throw error
            remote.putInstallation(installationId, accountId, installationRequest(token))
        }
    }

    private fun installationRequest(token: String?): InstallationRequestDto {
        val manager = NotificationManagerCompat.from(context)
        val info = context.packageManager.getPackageInfo(context.packageName, 0)
        val notificationsEnabled = manager.areNotificationsEnabled()
        return InstallationRequestDto(
            platform = "android",
            environment = ENVIRONMENT,
            buildNumber = PackageInfoCompat.getLongVersionCode(info).toString(),
            timeZone = TimeZone.getDefault().id,
            locale = context.appLocale().stripExtensions().toLanguageTag().take(MAX_FIELD_LENGTH),
            fcmToken = token,
            permission = if (notificationsEnabled) "authorized" else "denied",
            channelEnabled = notificationsEnabled &&
                manager.getNotificationChannel(PUSH_CHANNEL_ID)?.importance != NotificationManager.IMPORTANCE_NONE,
            observedAt = Instant.now().toString(),
            capabilities = CAPABILITIES,
        )
    }

    private suspend fun deleteFcmToken() {
        FirebaseMessaging.getInstance().deleteToken().await()
        store.clear()
    }
}
