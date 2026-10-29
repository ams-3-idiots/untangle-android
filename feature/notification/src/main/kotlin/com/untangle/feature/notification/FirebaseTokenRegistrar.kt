package com.untangle.feature.notification

import com.google.firebase.messaging.FirebaseMessaging
import com.untangle.core.analytics.crash.api.CrashReporter
import com.untangle.core.auth.TokenManager
import com.untangle.core.common.result.runCatchingCancellable
import com.untangle.core.network.error.HttpResponseException
import com.untangle.feature.notification.data.local.InstallationIdStore
import com.untangle.feature.notification.data.remote.datasource.NotificationInstallationRemoteDataSource
import com.untangle.feature.notification.data.remote.datasource.PROBLEM_ACCOUNT_CHANGED
import com.untangle.feature.notification.data.remote.datasource.conflictCode
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await
import java.util.concurrent.atomic.AtomicBoolean
import javax.inject.Inject
import javax.inject.Singleton

/**
 * 이 설치를 지금의 사용자 이름으로 서버에 등록하고(설치 id·FCM 토큰·알림 상태), 사용자가 바뀌거나
 * 사라지면 먼저 FCM 토큰을 지운다. 사용자 id가 없으면 보내지 않고, 실패는 Crashlytics 에만 남긴다 — 등록은 사용자가 시작한
 * 동작이 아니다.
 */
@Singleton
class FirebaseTokenRegistrar @Inject internal constructor(
    private val tokenManager: TokenManager,
    private val installationIds: InstallationIdStore,
    private val requests: InstallationRequestFactory,
    private val remote: NotificationInstallationRemoteDataSource,
    private val crashReporter: CrashReporter,
) {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val started = AtomicBoolean(false)
    private val tokenGeneration = MutableStateFlow(0)

    /** 사용자 id·토큰 세대 관찰을 켠다 — **컴포지션 루트가 부른다**. 두 번째 호출부터는 무시된다. */
    fun start() {
        if (!started.compareAndSet(false, true)) return
        scope.launch {
            var lastAccount: String? = null
            combine(tokenManager.userId, tokenGeneration) { userId, _ -> userId }
                .collect { userId ->
                    // 순차 collect 다 — 진행 중인 PUT 을 취소해도 서버 쓰기는 멈추지 않아, 늦게 끝난 옛 값이 새 값을 덮는다.
                    // 계정 비교다 — StateFlow 는 느린 PUT 동안의 A → null → B 에서 null 을 접을 수 있고, 게스트 → 로그인은 null 없이 바뀐다.
                    if (lastAccount != null && userId != lastAccount) deleteToken()
                    if (userId != null) registerInstallation(userId)
                    lastAccount = userId
                }
        }
    }

    // 토큰의 정본은 FCM SDK 라 받은 값을 들지 않고, 보낼 때 다시 묻는다.
    internal fun onNewToken() {
        tokenGeneration.update { it + 1 }
    }

    private suspend fun registerInstallation(accountId: String) {
        runCatchingCancellable {
            // 토큰을 못 받아도 설치 상태는 올린다 — 계약이 pushAddress 없음을 허용한다.
            val token = runCatchingCancellable { FirebaseMessaging.getInstance().token.await() }
                .onFailure(crashReporter::recordException)
                .getOrNull()
            val request = requests.create(token)
            try {
                remote.putInstallation(installationIds.idFor(accountId), accountId, request)
            } catch (conflict: HttpResponseException) {
                // 다른 계정이 쓰던 설치 id 는 서버가 409 account_changed 로 거절한다 — 새 id 로 한 번만 다시 보낸다.
                if (conflict.conflictCode() != PROBLEM_ACCOUNT_CHANGED) throw conflict
                remote.putInstallation(installationIds.renew(accountId), accountId, request)
            }
        }.onFailure(crashReporter::recordException)
    }

    // 계정이 바뀌거나 사라지면 이 설치의 토큰을 FCM 에서 지워 이전 사용자의 푸시가
    // 이 기기에 닿지 않게 하고, 같은 토큰이 두 설치에 묶여 409 로 거절되지 않게 한다. CacheCleaner 로 두지 않는다 — 그 계약은 네트워크 호출을 금지한다.
    private suspend fun deleteToken() {
        runCatchingCancellable {
            FirebaseMessaging.getInstance().deleteToken().await()
        }.onFailure(crashReporter::recordException)
    }
}
