package com.untangle.core.analytics

import android.content.Context
import android.os.Handler
import android.os.Looper
import com.microsoft.clarity.Clarity
import com.microsoft.clarity.ClarityConfig
import com.microsoft.clarity.models.LogLevel
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Microsoft Clarity 구현. 양 build type 모두 실제로 전송하고 `logLevel`만 갈린다.
 *
 * **마스킹은 코드가 정하지 않는다** — Clarity 3.0.0+에서 마스킹 모드는 대시보드 설정(Settings >
 * Masking)이고 SDK 기본은 `Balanced`(입력 필드·숫자·이메일만)다. 이 앱은 할 일 제목까지 가려야
 * 하므로 대시보드가 `Strict`여야 하며, 코드가 하는 일은 `clarityUnmask`를 **쓰지 않는 것**뿐이다.
 *
 * **전 API가 메인 스레드 전용**이라 모든 진입점이 [onMainThread]를 지난다([setUserId] 호출부는
 * 백그라운드 코루틴이다). 그 덕에 아래 상태는 전부 메인 스레드에서만 만져져 별도 동기화가 없다.
 */
@Singleton
internal class ClaritySessionRecorder @Inject constructor(
    @ApplicationContext private val context: Context,
) : SessionRecorder {

    private val mainHandler = Handler(Looper.getMainLooper())

    private var started = false
    private val screens = ArrayDeque<String>()
    private var userId: String? = null

    override fun start() = onMainThread {
        if (started) return@onMainThread
        started = true
        Clarity.initialize(context, ClarityConfig(projectId = PROJECT_ID, logLevel = LOG_LEVEL))
        // 초기화는 비동기이고 녹화 세션은 앱 수명과 별개로 시작·재개된다. 세션이 열리는 시점에
        // 다시 붙이지 않으면 그 전에 세팅한 값들이 실린 채로 녹화되지 않는다.
        Clarity.setOnSessionStartedCallback {
            userId?.let(Clarity::setCustomUserId)
            applyScreen()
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
        id?.let(Clarity::setCustomUserId)
    }

    /**
     * 스택이 빈 순간에는 손대지 않는다. 이름이 바뀔 때마다 Clarity가 새 페이지를 열기 때문에,
     * 화면 전환 사이의 찰나(이탈이 진입보다 먼저 처리된다)에 리셋을 보내면 전환마다 액티비티
     * 이름의 페이지가 하나씩 끼어든다.
     */
    private fun applyScreen() {
        screens.lastOrNull()?.let(Clarity::setCurrentScreenName)
    }

    private inline fun onMainThread(crossinline block: () -> Unit) {
        if (Looper.myLooper() == mainHandler.looper) block() else mainHandler.post { block() }
    }

    private companion object {
        /** 클라이언트 식별자이지 비밀이 아니다(google-services.json이 APK에 실리는 것과 같다). */
        const val PROJECT_ID = "xtxroeu43d"

        /**
         * debug도 문제만 남긴다 — `Verbose`/`Debug`는 캡처하는 프레임마다 여러 줄을 찍어 다른
         * 태그를 logcat 버퍼에서 밀어낸다. **초기화가 안 될 때만 일시적으로 `Verbose`로 올린다**
         * (Microsoft가 안내하는 용법이 그것이다). release는 아무것도 남기지 않는다.
         */
        val LOG_LEVEL = if (BuildConfig.DEBUG) LogLevel.Warning else LogLevel.None
    }
}
