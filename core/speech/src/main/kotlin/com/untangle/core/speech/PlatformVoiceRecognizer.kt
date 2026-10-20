package com.untangle.core.speech

import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.suspendCancellableCoroutine
import javax.inject.Inject
import kotlin.coroutines.resume

internal class PlatformVoiceRecognizer @Inject constructor(
    @ApplicationContext private val context: Context,
) : VoiceRecognizer {

    private var active: SpeechRecognizer? = null

    override val isAvailable: Boolean
        get() = SpeechRecognizer.isRecognitionAvailable(context)

    override suspend fun listen(onLevel: (Float) -> Unit, onText: (String) -> Unit): VoiceResult = suspendCancellableCoroutine { cont ->
        // 기본 엔진만 쓴다 — 온디바이스 인식기는 만들지 않는다.
        val recognizer = SpeechRecognizer.createSpeechRecognizer(context)
        active = recognizer

        // 세그먼트 세션은 말이 멈출 때마다 조각을 주고, 끝나거나 실패하면 그때까지 모은 조각을 결과로 낸다.
        val segments = mutableListOf<String>()

        fun finish(result: VoiceResult) {
            release(recognizer)
            if (cont.isActive) cont.resume(result)
        }

        fun finishSegments(failure: VoiceFailure) =
            finish(if (segments.isEmpty()) VoiceResult.Failed(failure) else VoiceResult.Text(segments.joinToString(" ")))

        recognizer.setRecognitionListener(object : RecognitionListener {
            override fun onResults(results: Bundle?) {
                topResult(results)?.let(segments::add)
                onText(segments.joinToString(" "))
                finishSegments(VoiceFailure.NoSpeech)
            }

            override fun onSegmentResults(segmentResults: Bundle) {
                topResult(segmentResults)?.let(segments::add)
                onText(segments.joinToString(" "))
            }

            override fun onEndOfSegmentedSession() = finishSegments(VoiceFailure.NoSpeech)

            override fun onError(error: Int) = finishSegments(voiceFailureOf(error))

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
        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
            .putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            .putExtra(RecognizerIntent.EXTRA_LANGUAGE, LANGUAGE)
        // 12 이하는 한 번만 듣는다(말이 멈추면 끝). 세그먼트를 모르는 엔진은 이 extra를 무시하고 onResults로 끝낸다.
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            intent.putExtra(RecognizerIntent.EXTRA_SEGMENTED_SESSION, RecognizerIntent.EXTRA_SPEECH_INPUT_MINIMUM_LENGTH_MILLIS)
                .putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_MINIMUM_LENGTH_MILLIS, SESSION_LIMIT_MILLIS)
        }
        recognizer.startListening(intent)
    }

    override fun stop() {
        active?.stopListening()
    }

    private fun release(recognizer: SpeechRecognizer) {
        recognizer.destroy()
        if (active === recognizer) active = null
    }
}

private fun topResult(results: Bundle?): String? =
    results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull()?.trim()?.takeIf { it.isNotEmpty() }

/** 엔진이 세그먼트 세션을 스스로 끝내지 않게 하는 넉넉한 값이다 — 듣기의 길이는 쓰는 쪽이 [VoiceRecognizer.stop]으로 정한다. */
private const val SESSION_LIMIT_MILLIS = 5 * 60_000L

/** onRmsChanged의 dB는 대략 -2(조용함)~10(큰 목소리)으로 온다. */
private fun levelOf(rmsdB: Float): Float = ((rmsdB + 2f) / 12f).coerceIn(0f, 1f)

/** 앱이 한국어 단일 로케일이다. */
private const val LANGUAGE = "ko-KR"

internal fun voiceFailureOf(error: Int): VoiceFailure = when (error) {
    SpeechRecognizer.ERROR_NO_MATCH, SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> VoiceFailure.NoSpeech
    SpeechRecognizer.ERROR_NETWORK, SpeechRecognizer.ERROR_NETWORK_TIMEOUT, SpeechRecognizer.ERROR_SERVER ->
        VoiceFailure.Network
    SpeechRecognizer.ERROR_RECOGNIZER_BUSY -> VoiceFailure.Busy
    else -> VoiceFailure.Other
}
