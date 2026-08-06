package com.untangle.core.analytics.replay.impl

import android.content.Context
import android.os.Handler
import android.os.Looper
import com.microsoft.clarity.Clarity
import com.microsoft.clarity.ClarityConfig
import com.microsoft.clarity.models.LogLevel
import com.untangle.core.analytics.BuildConfig
import com.untangle.core.analytics.replay.api.SessionRecorder
import com.untangle.core.analytics.replay.api.SessionRecordingPreference
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeoutOrNull
import javax.inject.Inject
import javax.inject.Singleton

/**
 * **마스킹은 코드가 정하지 않는다** — Clarity 3.0.0+에서 마스킹 모드는 대시보드 설정(Settings >
 * Masking)이고 SDK 기본은 `Balanced`(입력 필드·숫자·이메일만)다. 이 앱은 할 일 제목까지 가려야
 * 하므로 대시보드가 `Strict`여야 하며, 코드가 하는 일은 `clarityUnmask`를 **쓰지 않는 것**뿐이다.
 *
 * **[SessionRecordingPreference]가 꺼져 있으면 SDK를 초기화하지 않는다** — 초기화 후
 * [Clarity.pause]가 아니라 초기화 자체를 건너뛰어, 거부한 사용자의 프로세스에서는 수집이 0이 된다.
 *
 * **전 API가 메인 스레드 전용**이라 모든 진입점이 [onMainThread]를 지나고, 그 덕에 아래 상태는
 * 별도 동기화가 없다.
 */
@Singleton
internal class ClaritySessionRecorder @Inject constructor(
    @ApplicationContext private val context: Context,
    private val preference: SessionRecordingPreference,
) : SessionRecorder {

    private val mainHandler = Handler(Looper.getMainLooper())
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    private var started = false

    private var initialized = false

    private var applied: Boolean? = null

    private val screens = ArrayDeque<String>()
    private var userId: String? = null

    /**
     * **저장된 거부 여부를 동기적으로 읽고 나서** 초기화한다. Clarity는
     * `Application.ActivityLifecycleCallbacks`를 초기화 시점에 등록하고 **`onActivityResumed`
     * 에서만** 캡처를 붙이며, 이미 resume된 액티비티에 대한 따라잡기는 등록 이전에 관측한
     * "마지막 resume" 참조가 있을 때만 동작한다(SDK 3.8.3 바이트코드 확인). 콜드 스타트의
     * `onCreate → onStart → onResume`는 한 메인 스레드 메시지에서 끝나므로 어떤 비동기 읽기도
     * 그 뒤에 도착한다 = 그 프로세스는 앱을 백그라운드로 보냈다 돌아올 때까지 아무것도 녹화하지
     * 못한다.
     *
     * 타임아웃은 ANR 방지용 안전망이고, 만료 시에는 **수집하지 않는 쪽**으로 내려간다 —
     * "거부 기록이 없다"와 "답을 듣지 못했다"는 다른 상태다.
     */
    override fun start() = onMainThread {
        if (started) return@onMainThread
        started = true
        applyEnabled(readEnabledBlocking())
        scope.launch {
            preference.enabled.distinctUntilChanged().collect { enabled ->
                onMainThread { applyEnabled(enabled) }
            }
        }
    }

    override fun enterScreen(name: String) = onMainThread {
        screens.addLast(name)
        applyScreen()
    }

    override fun exitScreen(name: String) = onMainThread {
        val index = screens.lastIndexOf(name)
        if (index >= 0) screens.removeAt(index)
        applyScreen()
    }

    override fun setUserId(id: String?) = onMainThread {
        userId = id
        // 해제 API가 없다 — 로그아웃(null)은 다음 로그인이 덮어쓸 때까지 그대로 둔다.
        if (initialized) id?.let(Clarity::setCustomUserId)
    }

    private fun readEnabledBlocking(): Boolean = runBlocking {
        withTimeoutOrNull(PREFERENCE_READ_TIMEOUT_MS) { preference.enabled.first() } ?: false
    }

    /**
     * 끌 때 [Clarity.pause]는 이후만 멈춘다 — **그 전에 수집된 세션은 남는다**(SDK에 회수 API가
     * 없다). 이 사실은 설정 화면 문구가 밝힌다. 꺼진 상태로 시작한 프로세스는 초기화가 없었으므로
     * 켤 때 초기화하고, 그 경우 캡처는 다음 포그라운드 진입부터 붙는다([start]의 resume 제약).
     */
    private fun applyEnabled(enabled: Boolean) {
        if (applied == enabled) return
        applied = enabled
        when {
            !enabled -> if (initialized) Clarity.pause()
            initialized -> Clarity.resume()
            else -> initialize()
        }
    }

    private fun initialize() {
        initialized = true
        Clarity.initialize(context, ClarityConfig(projectId = PROJECT_ID, logLevel = LOG_LEVEL))
        // 초기화는 비동기이고 녹화 세션은 앱 수명과 별개로 열린다 — 세션이 열리는 시점에 다시
        // 붙이지 않으면 그 전에 세팅한 값들이 실린 채로 녹화되지 않는다.
        Clarity.setOnSessionStartedCallback {
            userId?.let(Clarity::setCustomUserId)
            applyScreen()
        }
    }

    /**
     * 이름이 바뀔 때마다 Clarity가 새 페이지를 연다 — 스택이 빈 찰나(이탈이 진입보다 먼저
     * 처리된다)에 리셋을 보내면 전환마다 액티비티 이름의 페이지가 하나씩 끼어든다.
     */
    private fun applyScreen() {
        if (!initialized) return
        screens.lastOrNull()?.let(Clarity::setCurrentScreenName)
    }

    private inline fun onMainThread(crossinline block: () -> Unit) {
        if (Looper.myLooper() == mainHandler.looper) block() else mainHandler.post { block() }
    }

    private companion object {
        /** 클라이언트 식별자이지 비밀이 아니다(google-services.json이 APK에 실리는 것과 같다). */
        const val PROJECT_ID = "xtxroeu43d"

        const val PREFERENCE_READ_TIMEOUT_MS = 1_000L

        /**
         * `Verbose`/`Debug`는 캡처하는 프레임마다 여러 줄을 찍어 다른 태그를 logcat 버퍼에서
         * 밀어낸다 — 초기화가 안 될 때만 일시적으로 올린다(Microsoft가 안내하는 용법).
         */
        val LOG_LEVEL = if (BuildConfig.DEBUG) LogLevel.Warning else LogLevel.None
    }
}
