package com.untangle.core.analytics.attribution

import android.content.Context
import android.util.Log
import com.android.installreferrer.api.InstallReferrerClient
import com.android.installreferrer.api.InstallReferrerClient.InstallReferrerResponse
import com.android.installreferrer.api.InstallReferrerStateListener
import com.untangle.core.analytics.BuildConfig
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.suspendCancellableCoroutine
import java.util.concurrent.atomic.AtomicBoolean
import javax.inject.Inject
import kotlin.coroutines.resume

/**
 * Play가 이 설치에 대해 돌려준 답. 문자열 해석(utm 파싱·분류)은 호출자 몫이다 — 이 모듈은 분류 체계를
 * 모른다.
 */
sealed interface InstallReferrerResult {
    /** 디코딩된 쿼리 문자열. referrer 없는 설치도 여기로 온다(`utm_source=google-play&utm_medium=organic`). */
    data class Available(val referrer: String) : InstallReferrerResult

    /** 다시 물어도 답이 바뀌지 않는다. */
    data class Terminal(val code: Int) : InstallReferrerResult

    /** 다음 콜드스타트에 다시 물을 가치가 있다(Play 서비스 일시 불가·연결 예외). */
    data class Transient(val code: Int) : InstallReferrerResult
}

class InstallReferrer @Inject constructor(
    @ApplicationContext private val context: Context,
) {

    suspend fun fetch(): InstallReferrerResult {
        val client = InstallReferrerClient.newBuilder(context).build()
        try {
            return suspendCancellableCoroutine { continuation ->
                // 두 콜백은 ServiceConnection을 타고 메인 스레드로 직렬화되지만 그 보장은 SDK의 것이다 —
                // 재개는 정확히 한 번이어야 하므로 우리 쪽에서 원자 게이트로 잠근다. 취소된 continuation의 resume은 무시된다.
                val resumed = AtomicBoolean(false)
                fun resumeOnce(responseCode: Int, result: InstallReferrerResult) {
                    if (!resumed.compareAndSet(false, true)) return
                    logResult(responseCode, result)
                    continuation.resume(result)
                }

                val listener = object : InstallReferrerStateListener {
                    override fun onInstallReferrerSetupFinished(responseCode: Int) {
                        resumeOnce(responseCode, classifyResponse(responseCode) { client.installReferrer.installReferrer })
                    }

                    // 설정이 끝난 뒤에도 올 수 있다 — 이미 답한 continuation은 건드리지 않는다.
                    override fun onInstallReferrerServiceDisconnected() {
                        resumeOnce(
                            InstallReferrerResponse.SERVICE_DISCONNECTED,
                            InstallReferrerResult.Transient(InstallReferrerResponse.SERVICE_DISCONNECTED),
                        )
                    }
                }
                // 일부 기기는 바인딩 자체를 거부한다(SecurityException) — 연결을 못 연 것과 같은 뜻이다.
                try {
                    client.startConnection(listener)
                } catch (e: RuntimeException) {
                    resumeOnce(
                        InstallReferrerResponse.SERVICE_UNAVAILABLE,
                        InstallReferrerResult.Transient(InstallReferrerResponse.SERVICE_UNAVAILABLE),
                    )
                }
            }
        } finally {
            // 닫지 않으면 ServiceConnection이 샌다. 연결 전 상태에서의 endConnection은 no-op이다.
            try {
                client.endConnection()
            } catch (ignored: RuntimeException) {
            }
        }
    }

    // debug 전용 — unknown 코호트가 어느 경로(미지원·일시 실패 소진·utm_medium 없음)인지 가릴 유일한 단서다. referrer 본문은 싣지 않는다.
    private fun logResult(responseCode: Int, result: InstallReferrerResult) {
        if (!BuildConfig.DEBUG) return
        Log.d(TAG, "install referrer response=$responseCode -> ${result::class.simpleName}")
    }
}

/** [referrer]는 `OK`일 때만 호출되고, 그 호출이 던지거나 null이면 답이 없는 것으로(일시) 본다. */
internal fun classifyResponse(responseCode: Int, referrer: () -> String?): InstallReferrerResult =
    when (responseCode) {
        InstallReferrerResponse.OK -> try {
            referrer()?.let { InstallReferrerResult.Available(it) }
                ?: InstallReferrerResult.Transient(responseCode)
        } catch (e: Exception) {
            InstallReferrerResult.Transient(responseCode)
        }

        InstallReferrerResponse.FEATURE_NOT_SUPPORTED,
        InstallReferrerResponse.DEVELOPER_ERROR,
        -> InstallReferrerResult.Terminal(responseCode)

        else -> InstallReferrerResult.Transient(responseCode)
    }

private const val TAG = "UntangleAttribution"
