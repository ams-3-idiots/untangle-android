package com.untangle.core.stt

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.suspendCancellableCoroutine
import javax.inject.Inject
import kotlin.coroutines.resume

internal class UntangleSpeechRecognizer @Inject constructor(
    @ApplicationContext private val context: Context,
) : SpeechRecognizer {

    private var active: android.speech.SpeechRecognizer? = null
    private var stopRequested = false

    override val isAvailable: Boolean
        get() = android.speech.SpeechRecognizer.isRecognitionAvailable(context)

    override suspend fun listen(onLevel: (Float) -> Unit, onText: (String) -> Unit): VoiceResult = suspendCancellableCoroutine { cont ->
        // 기본 엔진만 쓴다 — 온디바이스 인식기는 만들지 않는다.
        val recognizer = android.speech.SpeechRecognizer.createSpeechRecognizer(context)
        active = recognizer
        stopRequested = false

        // 기본 엔진은 말이 멈추면 세션을 끝내고 길이·세그먼트 extra를 무시한다(S21 Google 음성 서비스 실측).
        // 그래서 stop()까지 세션을 다시 열고 조각을 모은다. 다시 여는 틈에 시작한 말은 앞이 빠질 수 있다.
        val segments = mutableListOf<String>()
        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
            .putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            .putExtra(RecognizerIntent.EXTRA_LANGUAGE, recognitionLanguage())

        fun finish(failure: VoiceFailure) {
            release(recognizer)
            val result = if (segments.isEmpty()) VoiceResult.Failed(failure) else VoiceResult.Text(segments.joinToString(" "))
            if (cont.isActive) cont.resume(result)
        }

        recognizer.setRecognitionListener(object : RecognitionListener {
            override fun onResults(results: Bundle?) {
                topResult(results)?.let(segments::add)
                onText(segments.joinToString(" "))
                if (stopRequested) finish(VoiceFailure.NoSpeech) else recognizer.startListening(intent)
            }

            override fun onError(error: Int) {
                val failure = voiceFailureOf(error)
                // 무음은 실패가 아니라 쉬는 중이다 — stop() 전이면 계속 듣는다.
                if (failure == VoiceFailure.NoSpeech && !stopRequested) recognizer.startListening(intent) else finish(failure)
            }

            override fun onReadyForSpeech(params: Bundle?) = Unit
            override fun onBeginningOfSpeech() = Unit
            override fun onRmsChanged(rmsdB: Float) = onLevel(levelOf(rmsdB))
            override fun onBufferReceived(buffer: ByteArray?) = Unit
            override fun onEndOfSpeech() = Unit
            override fun onPartialResults(partialResults: Bundle?) = Unit
            override fun onEvent(eventType: Int, params: Bundle?) = Unit
        })
        // 취소는 부른 쪽(메인 스레드)에서 바로 실행된다.
        cont.invokeOnCancellation {
            recognizer.cancel()
            release(recognizer)
        }
        recognizer.startListening(intent)
    }

    // APK 언어 리소스가 지원 언어뿐이라(app localeFilters) 플랫폼이 고른 언어가 0번에 오고, 지원 언어가 없으면 화면처럼 영어다.
    private fun recognitionLanguage(): String {
        val locale = context.resources.configuration.locales[0]
        val region = when (locale.language) {
            "ko" -> "KR"
            "ja" -> "JP"
            "de" -> "DE"
            "es" -> "ES"
            "en" -> "US"
            else -> return "en-US"
        }
        return "${locale.language}-${locale.country.ifEmpty { region }}"
    }

    override fun stop() {
        stopRequested = true
        active?.stopListening()
    }

    private fun release(recognizer: android.speech.SpeechRecognizer) {
        recognizer.destroy()
        if (active === recognizer) active = null
    }
}

private fun topResult(results: Bundle?): String? =
    results?.getStringArrayList(android.speech.SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull()?.trim()?.takeIf { it.isNotEmpty() }

/** onRmsChanged의 dB는 대략 -2(조용함)~10(큰 목소리)으로 온다. */
private fun levelOf(rmsdB: Float): Float = ((rmsdB + 2f) / 12f).coerceIn(0f, 1f)

internal fun voiceFailureOf(error: Int): VoiceFailure = when (error) {
    android.speech.SpeechRecognizer.ERROR_NO_MATCH, android.speech.SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> VoiceFailure.NoSpeech
    android.speech.SpeechRecognizer.ERROR_NETWORK, android.speech.SpeechRecognizer.ERROR_NETWORK_TIMEOUT, android.speech.SpeechRecognizer.ERROR_SERVER ->
        VoiceFailure.Network
    android.speech.SpeechRecognizer.ERROR_RECOGNIZER_BUSY -> VoiceFailure.Busy
    else -> VoiceFailure.Other
}
