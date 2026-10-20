package com.untangle.core.speech.di

import com.untangle.core.speech.PlatformVoiceRecognizer
import com.untangle.core.speech.VoiceRecognizer
import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent

@Module
@InstallIn(SingletonComponent::class)
internal abstract class SpeechModule {
    @Binds
    abstract fun bindVoiceRecognizer(impl: PlatformVoiceRecognizer): VoiceRecognizer
}
