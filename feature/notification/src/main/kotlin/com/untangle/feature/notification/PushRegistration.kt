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
import com.untangle.core.network.BuildConfig
import com.untangle.core.network.error.HttpResponseException
import com.untangle.feature.notification.data.local.NotificationDataStore
import com.untangle.feature.notification.data.remote.datasource.NotificationInstallationRemoteDataSource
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
import java.util.Locale
import java.util.TimeZone
import java.util.concurrent.atomic.AtomicBoolean
import javax.inject.Inject
import javax.inject.Singleton

// 서버 푸시 채널 id. 게시기와 같은 값이어야 한다.
private const val SERVER_PUSH_CHANNEL_ID = "server_push"

// 서버 계약(`environment`)은 호출한 서버와 같아야 한다 — flavor 가 아니라 실제 base URL 에서 읽는다.
private val ENVIRONMENT = if (URI(BuildConfig.BASE_URL).host.orEmpty().startsWith("dev-")) "dev" else "prod"

// 이 설치가 받을 수 있는 서버 푸시 종류. 개인 소식 푸시를 받게 되면 "personal_notice_v1" 을 더한다.
private val CAPABILITIES: List<String> = emptyList()

private const val MAX_FIELD_LENGTH = 40

/**
 * 이 기기를 지금의 사용자 이름으로 서버에 푸시 대상으로 등록하고(설치 id·FCM 토큰·알림 상태), 토큰이 다른 계정
 * 이름으로 살아 있으면 먼저 FCM 토큰을 지운다. 사용자 id가 없으면 보내지 않고, 실패는 Crashlytics 에만 남긴다 —
 * 등록은 사용자가 시작한 동작이 아니다.
 */
@Singleton
class PushRegistration @Inject internal constructor(
    @ApplicationContext private val context: Context,
    private val tokenManager: TokenManager,
    private val store: NotificationDataStore,
    private val remote: NotificationInstallationRemoteDataSource,
    private val crashReporter: CrashReporter,
) {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val started = AtomicBoolean(false)
    private val fcmTokenRefreshCount = MutableStateFlow(0)

    /** 사용자 id·FCM 토큰 갱신 관찰을 켠다 — **컴포지션 루트가 부른다**. 두 번째 호출부터는 무시된다. */
    fun start() {
        if (!started.compareAndSet(false, true)) return
        scope.launch {
            // 하이드레이션 전의 null 은 "아직 모른다"다 — 그 값으로 토큰을 지우거나 등록을 건너뛰지 않는다.
            tokenManager.authState.first { it != AuthState.Loading }
            combine(tokenManager.userId, fcmTokenRefreshCount) { userId, _ -> userId }
                .collect { userId ->
                    // 순차 collect 다 — 진행 중인 PUT 을 취소해도 서버 쓰기는 멈추지 않아, 늦게 끝난 옛 값이 새 값을 덮는다.
                    // 한 방출의 실패는 여기서 끝낸다 — 밖으로 나가면 유일한 수집이 죽어 그 뒤의 계정·토큰 변경이 전부 버려진다.
                    runCatchingCancellable {
                        // 저장된 소유 계정과 비교한다 — StateFlow 는 중간 null 을 접고, 프로세스가 바뀌면 메모리 비교는 처음부터다.
                        val owner = store.tokenOwner()
                        if (owner != null && owner != userId) deleteFcmToken()
                        if (userId != null) sendPushToken(userId)
                    }.onFailure(crashReporter::recordException)
                }
        }
    }

    // 토큰의 정본은 FCM SDK 라 받은 값을 들지 않고, 보낼 때 다시 묻는다.
    internal fun onNewToken() {
        fcmTokenRefreshCount.update { it + 1 }
    }

    private suspend fun sendPushToken(accountId: String) {
        val token = fcmTokenOrNull()
        // 서버 등록보다 먼저 적는다 — 등록이 실패해도 토큰은 이 계정 이름으로 FCM 에 살아 있다.
        store.setTokenOwner(accountId)
        val installationId = store.installationId(accountId)
        try {
            remote.putInstallation(installationId, accountId, installationRequest(token))
        } catch (error: HttpResponseException) {
            // 서버가 가진 관측보다 과거일 때만 지금 상태를 새로 관측해 한 번 다시 보낸다 — 다른 409·4xx·5xx 는 그대로 던진다.
            if (error.errorCode() != PROBLEM_STALE_OBSERVATION) throw error
            remote.putInstallation(installationId, accountId, installationRequest(token))
        }
    }

    // 토큰을 못 받아도 설치 상태는 올린다 — 계약이 fcmToken null 을 허용한다.
    private suspend fun fcmTokenOrNull(): String? =
        runCatchingCancellable { FirebaseMessaging.getInstance().token.await() }
            .onFailure(crashReporter::recordException)
            .getOrNull()

    /** 지금 이 설치의 상태를 서버 계약의 본문으로 읽는다. 관측 시각은 만드는 순간이다. */
    private fun installationRequest(token: String?): InstallationRequestDto {
        val manager = NotificationManagerCompat.from(context)
        val info = context.packageManager.getPackageInfo(context.packageName, 0)
        val notificationsEnabled = manager.areNotificationsEnabled()
        return InstallationRequestDto(
            platform = "android",
            environment = ENVIRONMENT,
            buildNumber = PackageInfoCompat.getLongVersionCode(info).toString(),
            timeZone = TimeZone.getDefault().id,
            locale = Locale.getDefault().toLanguageTag().take(MAX_FIELD_LENGTH),
            fcmToken = token,
            permission = if (notificationsEnabled) "authorized" else "denied",
            // 채널이 없으면(게시기가 첫 게시 때 만든다) 아직 생성 전이라 받을 수 있는 상태다 — 차단은 importance NONE 뿐이다.
            channelEnabled = notificationsEnabled &&
                manager.getNotificationChannel(SERVER_PUSH_CHANNEL_ID)?.importance != NotificationManager.IMPORTANCE_NONE,
            observedAt = Instant.now().toString(),
            capabilities = CAPABILITIES,
        )
    }

    // 다른 계정 이름으로 살아 있는 토큰을 FCM 에서 지워 이전 사용자의 푸시가 이 기기에 닿지 않게 하고, 같은 토큰이
    // 두 설치에 묶여 409 로 거절되지 않게 한다. 실패는 던진다 — 못 지웠으면 등록하지 않고 다음 보내는 때에 다시 지운다.
    // CacheCleaner 로 두지 않는다 — 그 계약은 네트워크 호출을 금지한다.
    private suspend fun deleteFcmToken() {
        FirebaseMessaging.getInstance().deleteToken().await()
        store.setTokenOwner(null)
    }
}
