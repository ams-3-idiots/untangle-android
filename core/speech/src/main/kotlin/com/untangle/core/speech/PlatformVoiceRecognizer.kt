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
        get() = SpeechRecognizer.isRecognitionAvailable(context) || onDeviceAvailable()

    override suspend fun listen(): VoiceResult = suspendCancellableCoroutine { cont ->
        val recognizer = if (onDeviceAvailable()) {
            SpeechRecognizer.createOnDeviceSpeechRecognizer(context)
        } else {
            SpeechRecognizer.createSpeechRecognizer(context)
        }
        active = recognizer

        fun finish(result: VoiceResult) {
            release(recognizer)
            if (cont.isActive) cont.resume(result)
        }

        recognizer.setRecognitionListener(object : RecognitionListener {
            override fun onResults(results: Bundle?) {
                val text = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                    ?.firstOrNull()?.trim().orEmpty()
                finish(if (text.isEmpty()) VoiceResult.Failed(VoiceFailure.NoSpeech) else VoiceResult.Text(text))
            }

            override fun onError(error: Int) = finish(VoiceResult.Failed(voiceFailureOf(error)))

            override fun onReadyForSpeech(params: Bundle?) = Unit
            override fun onBeginningOfSpeech() = Unit
            override fun onRmsChanged(rmsdB: Float) = Unit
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
        recognizer.startListening(
            Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
                .putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                .putExtra(RecognizerIntent.EXTRA_LANGUAGE, LANGUAGE),
        )
    }

    override fun stop() {
        active?.stopListening()
    }

    private fun release(recognizer: SpeechRecognizer) {
        recognizer.destroy()
        if (active === recognizer) active = null
    }

    // 온디바이스 엔진 API는 31부터 있지만 31·32는 기본 엔진을 쓰기로 했다(정본: 챗 음성 입력 테크스펙).
    private fun onDeviceAvailable(): Boolean =
        Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            SpeechRecognizer.isOnDeviceRecognitionAvailable(context)
}

/** 앱이 한국어 단일 로케일이다. */
private const val LANGUAGE = "ko-KR"

internal fun voiceFailureOf(error: Int): VoiceFailure = when (error) {
    SpeechRecognizer.ERROR_NO_MATCH, SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> VoiceFailure.NoSpeech
    SpeechRecognizer.ERROR_NETWORK, SpeechRecognizer.ERROR_NETWORK_TIMEOUT, SpeechRecognizer.ERROR_SERVER ->
        VoiceFailure.Network
    SpeechRecognizer.ERROR_RECOGNIZER_BUSY -> VoiceFailure.Busy
    else -> VoiceFailure.Other
}
