package com.untangle.feature.notification

import com.google.firebase.messaging.FirebaseMessaging
import com.untangle.core.analytics.crash.api.CrashReporter
import com.untangle.core.auth.TokenManager
import com.untangle.core.common.result.runCatchingCancellable
import com.untangle.core.datastore.settings.SettingsPreferencesDataSource
import com.untangle.feature.notification.data.remote.datasource.FirebaseTokenRemoteDataSource
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await
import java.util.TimeZone
import java.util.concurrent.atomic.AtomicBoolean
import javax.inject.Inject
import javax.inject.Singleton

/**
 * 이 설치의 FCM 토큰을 지금의 사용자와 알림 허용 값으로 서버에 올리고, 사용자가 사라지면 FCM 에서
 * 지운다. 사용자 id가 없으면 보내지 않고, 실패는 Crashlytics 에만 남긴다 — 등록은 사용자가 시작한
 * 동작이 아니다.
 */
@Singleton
class FirebaseTokenRegistrar @Inject internal constructor(
    private val tokenManager: TokenManager,
    private val settings: SettingsPreferencesDataSource,
    private val remote: FirebaseTokenRemoteDataSource,
    private val crashReporter: CrashReporter,
) {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val started = AtomicBoolean(false)
    private val tokenGeneration = MutableStateFlow(0)

    /** 사용자 id·허용 값·토큰 세대 관찰을 켠다 — **컴포지션 루트가 부른다**. 두 번째 호출부터는 무시된다. */
    fun start() {
        if (!started.compareAndSet(false, true)) return
        scope.launch {
            var hadUser = false
            combine(tokenManager.userId, settings.reminderEnabled, tokenGeneration) { userId, enabled, _ ->
                userId to enabled
            }.collect { (userId, enabled) ->
                // 순차 collect 다 — 진행 중인 PUT 을 취소해도 서버 쓰기는 멈추지 않아, 늦게 끝난 옛 값이 새 값을 덮는다.
                when {
                    userId != null -> registerToken(enabled)
                    hadUser -> deleteToken()
                }
                hadUser = userId != null
            }
        }
    }

    // 토큰의 정본은 FCM SDK 라 받은 값을 들지 않고, 보낼 때 다시 묻는다.
    internal fun onNewToken() {
        tokenGeneration.update { it + 1 }
    }

    private suspend fun registerToken(enabled: Boolean) {
        runCatchingCancellable {
            remote.putFirebaseToken(FirebaseMessaging.getInstance().token.await(), enabled, TimeZone.getDefault().id)
        }.onFailure(crashReporter::recordException)
    }

    // 세션이 사라지면(앱 초기화·로그아웃·강제 로그아웃) 이 설치의 토큰을 FCM 에서 지워 이전 사용자의 푸시가
    // 이 기기에 닿지 않게 한다. CacheCleaner 로 두지 않는다 — 그 계약은 네트워크 호출을 금지한다.
    private suspend fun deleteToken() {
        runCatchingCancellable {
            FirebaseMessaging.getInstance().deleteToken().await()
        }.onFailure(crashReporter::recordException)
    }
}
