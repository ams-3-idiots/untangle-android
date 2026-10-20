package com.untangle.core.speech

import android.speech.SpeechRecognizer
import com.google.common.truth.Truth.assertThat
import org.junit.Test

class VoiceFailureTest {

    @Test
    fun `플랫폼 오류는 네 이유로 묶이고 표에 없는 오류는 Other다`() {
        val expected = mapOf(
            SpeechRecognizer.ERROR_NO_MATCH to VoiceFailure.NoSpeech,
            SpeechRecognizer.ERROR_SPEECH_TIMEOUT to VoiceFailure.NoSpeech,
            SpeechRecognizer.ERROR_NETWORK to VoiceFailure.Network,
            SpeechRecognizer.ERROR_NETWORK_TIMEOUT to VoiceFailure.Network,
            SpeechRecognizer.ERROR_SERVER to VoiceFailure.Network,
            SpeechRecognizer.ERROR_RECOGNIZER_BUSY to VoiceFailure.Busy,
            SpeechRecognizer.ERROR_AUDIO to VoiceFailure.Other,
            SpeechRecognizer.ERROR_CLIENT to VoiceFailure.Other,
            SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS to VoiceFailure.Other,
            SpeechRecognizer.ERROR_SERVER_DISCONNECTED to VoiceFailure.Other,
            SpeechRecognizer.ERROR_LANGUAGE_NOT_SUPPORTED to VoiceFailure.Other,
            -1 to VoiceFailure.Other,
        )
        expected.forEach { (error, reason) -> assertThat(voiceFailureOf(error)).isEqualTo(reason) }
    }
}
