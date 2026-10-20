package com.untangle.core.stt.di

import com.untangle.core.stt.UntangleSpeechRecognizer
import com.untangle.core.stt.SpeechRecognizer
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
