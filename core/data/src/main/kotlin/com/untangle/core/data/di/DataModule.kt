package com.untangle.core.data.di

import com.untangle.core.data.repository.NoteRepository
import com.untangle.core.data.repository.OfflineFirstNoteRepository
import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

/**
 * Binds the public data-API interfaces to their offline-first implementations.
 * Feature modules inject the interfaces; the impls stay internal to core:data.
 */
@Module
@InstallIn(SingletonComponent::class)
internal abstract class DataModule {

    @Binds
    @Singleton
    abstract fun bindNoteRepository(impl: OfflineFirstNoteRepository): NoteRepository
}
