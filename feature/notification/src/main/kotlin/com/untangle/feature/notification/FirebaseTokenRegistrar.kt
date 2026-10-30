package com.untangle.feature.notification

import com.google.firebase.messaging.FirebaseMessaging
import com.untangle.core.analytics.crash.api.CrashReporter
import com.untangle.core.auth.AuthState
import com.untangle.core.auth.TokenManager
import com.untangle.core.common.result.runCatchingCancellable
import com.untangle.core.network.error.HttpResponseException
import com.untangle.feature.notification.data.local.InstallationIdStore
import com.untangle.feature.notification.data.remote.datasource.NotificationInstallationRemoteDataSource
import com.untangle.feature.notification.data.remote.datasource.PROBLEM_ACCOUNT_CHANGED
import com.untangle.feature.notification.data.remote.datasource.PROBLEM_STALE_OBSERVATION
import com.untangle.feature.notification.data.remote.dto.InstallationRequestDto
import com.untangle.feature.notification.data.remote.datasource.conflictCode
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await
import java.util.concurrent.atomic.AtomicBoolean
import javax.inject.Inject
import javax.inject.Singleton

/**
 * 이 설치를 지금의 사용자 이름으로 서버에 등록하고(설치 id·FCM 토큰·알림 상태), 토큰이 다른 계정 이름으로 살아 있으면
 * 먼저 FCM 토큰을 지운다. 사용자 id가 없으면 보내지 않고, 실패는 Crashlytics 에만 남긴다 — 등록은 사용자가 시작한
 * 동작이 아니다.
 */
@Singleton
class FirebaseTokenRegistrar @Inject internal constructor(
    private val tokenManager: TokenManager,
    private val installationIds: InstallationIdStore,
    private val requests: InstallationRequestFactory,
    private val remote: NotificationInstallationRemoteDataSource,
    private val pushNotifier: PushNotifier,
    private val crashReporter: CrashReporter,
) {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val started = AtomicBoolean(false)
    private val tokenGeneration = MutableStateFlow(0)
    // 서버는 최초 등록과 등록 정보 변경 때만 갱신을 받는다 — 이 프로세스에서 마지막으로 올린 (계정, 본문)과 같으면 보내지 않는다.
    private var lastRegistered: Pair<String, InstallationRequestDto>? = null

    /** 사용자 id·토큰 세대 관찰을 켠다 — **컴포지션 루트가 부른다**. 두 번째 호출부터는 무시된다. */
    fun start() {
        if (!started.compareAndSet(false, true)) return
        scope.launch {
            // 하이드레이션 전의 null 은 "아직 모른다"다 — 그 값으로 토큰을 지우거나 등록을 건너뛰지 않는다.
            tokenManager.authState.first { it != AuthState.Loading }
            combine(tokenManager.userId, tokenGeneration) { userId, _ -> userId }
                .collect { userId ->
                    // 순차 collect 다 — 진행 중인 PUT 을 취소해도 서버 쓰기는 멈추지 않아, 늦게 끝난 옛 값이 새 값을 덮는다.
                    // 한 방출의 실패는 여기서 끝낸다 — 밖으로 나가면 유일한 수집이 죽어 그 뒤의 계정·토큰 변경이 전부 버려진다.
                    runCatchingCancellable {
                        // 저장된 소유 계정과 비교한다 — StateFlow 는 중간 null 을 접고, 프로세스가 바뀌면 메모리 비교는 처음부터다.
                        val owner = installationIds.tokenOwner()
                        if (owner != null && owner != userId) {
                            // 토큰 삭제보다 먼저 — 삭제가 실패해도 앞 계정의 알림은 트레이에서 사라져야 한다.
                            pushNotifier.cancelAll()
                            deleteToken()
                        }
                        if (userId != null) registerInstallation(userId)
                    }.onFailure(crashReporter::recordException)
                }
        }
    }

    // 토큰의 정본은 FCM SDK 라 받은 값을 들지 않고, 보낼 때 다시 묻는다.
    internal fun onNewToken() {
        tokenGeneration.update { it + 1 }
    }

    private suspend fun registerInstallation(accountId: String) {
        // 토큰을 못 받아도 설치 상태는 올린다 — 계약이 fcmToken null 을 허용한다.
        val token = runCatchingCancellable { FirebaseMessaging.getInstance().token.await() }
            .onFailure(crashReporter::recordException)
            .getOrNull()
        val request = requests.create(token)
        if (isUnchanged(accountId, request)) return
        // 서버 등록보다 먼저 적는다 — 등록이 실패해도 토큰은 이 계정 이름으로 FCM 에 살아 있다.
        installationIds.setTokenOwner(accountId)
        val installationId = installationIds.idFor(accountId)
        try {
            remote.putInstallation(installationId, accountId, request)
        } catch (conflict: HttpResponseException) {
            // 409 는 코드로 가른다 — 둘 다 한 번만 다시 보내고, 다른 409·4xx·5xx 는 그대로 던진다.
            when (conflict.conflictCode()) {
                // 다른 계정이 쓰던 설치 id 다 — 새 id 로.
                PROBLEM_ACCOUNT_CHANGED -> remote.putInstallation(installationIds.renew(accountId), accountId, request)
                // 서버가 가진 관측보다 과거다 — 지금 상태를 새로 관측해서.
                PROBLEM_STALE_OBSERVATION -> remote.putInstallation(installationId, accountId, requests.create(token))
                else -> throw conflict
            }
        }
        lastRegistered = accountId to request
    }

    private fun isUnchanged(accountId: String, request: InstallationRequestDto): Boolean {
        val (account, sent) = lastRegistered ?: return false
        return account == accountId && request.copy(observedAt = sent.observedAt) == sent
    }

    // 다른 계정 이름으로 살아 있는 토큰을 FCM 에서 지워 이전 사용자의 푸시가 이 기기에 닿지 않게 하고, 같은 토큰이
    // 두 설치에 묶여 409 로 거절되지 않게 한다. 실패는 던진다 — 못 지웠으면 등록하지 않고 다음 보내는 때에 다시 지운다.
    // CacheCleaner 로 두지 않는다 — 그 계약은 네트워크 호출을 금지한다.
    private suspend fun deleteToken() {
        FirebaseMessaging.getInstance().deleteToken().await()
        installationIds.setTokenOwner(null)
    }
}
