package com.untangle.core.calendar.di

import com.untangle.core.calendar.AndroidDeviceCalendarDataSource
import com.untangle.core.calendar.DeviceCalendarDataSource
import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent

@Module
@InstallIn(SingletonComponent::class)
internal abstract class CalendarModule {
    @Binds
    abstract fun bindDeviceCalendarDataSource(impl: AndroidDeviceCalendarDataSource): DeviceCalendarDataSource
}
