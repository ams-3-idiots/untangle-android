package com.untangle.core.speech.di

import com.untangle.core.speech.UntangleSpeechRecognizer
import com.untangle.core.speech.SpeechRecognizer
import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent

@Module
@InstallIn(SingletonComponent::class)
internal abstract class SpeechModule {
    @Binds
    abstract fun bindSpeechRecognizer(impl: UntangleSpeechRecognizer): SpeechRecognizer
}
