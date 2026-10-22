package com.untangle.core.stt

import android.content.Context
import android.content.res.Configuration
import android.speech.RecognizerIntent
import androidx.test.core.app.ApplicationProvider
import com.google.common.truth.Truth.assertThat
import java.util.Locale
import kotlinx.coroutines.async
import kotlinx.coroutines.test.runTest
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class SpeechLocaleTest {
    @Test
    fun `recognition request follows app language while process locale differs`() = runTest {
        val original = Locale.getDefault()
        try {
            Locale.setDefault(Locale.KOREA)
            for ((locale, tag) in listOf(Locale.GERMANY to "de-DE", Locale.JAPAN to "ja-JP", Locale.forLanguageTag("es-MX") to "es-MX", Locale.US to "en-US", Locale.JAPANESE to "ja-JP", Locale.KOREA to "ko-KR", Locale.FRANCE to "en-US")) {
                val application = ApplicationProvider.getApplicationContext<Context>()
                val context = application.createConfigurationContext(Configuration(application.resources.configuration).apply {
                    setLocale(locale)
                })
                val recognizer = UntangleSpeechRecognizer(context)
                val listening = async { recognizer.listen() }
                testScheduler.runCurrent()
                shadowOf(android.os.Looper.getMainLooper()).idle()
                val platform = org.robolectric.shadows.ShadowSpeechRecognizer.getLatestSpeechRecognizer()
                assertThat(shadowOf(platform).lastRecognizerIntent.getStringExtra(RecognizerIntent.EXTRA_LANGUAGE)).isEqualTo(tag)
                listening.cancel()
                testScheduler.runCurrent()
            }
        } finally {
            Locale.setDefault(original)
        }
    }
}
