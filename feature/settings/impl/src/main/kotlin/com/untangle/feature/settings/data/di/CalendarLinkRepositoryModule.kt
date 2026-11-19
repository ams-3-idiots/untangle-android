package com.untangle.feature.settings.data.di

import com.untangle.feature.settings.data.repository.CalendarLinkRepositoryImpl
import com.untangle.feature.settings.domain.repository.CalendarLinkRepository
import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent

@Module
@InstallIn(SingletonComponent::class)
internal abstract class CalendarLinkRepositoryModule {

    @Binds
    abstract fun bindCalendarLinkRepository(impl: CalendarLinkRepositoryImpl): CalendarLinkRepository
}
