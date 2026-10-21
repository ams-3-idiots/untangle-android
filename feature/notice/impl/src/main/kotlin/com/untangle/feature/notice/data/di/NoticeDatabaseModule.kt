package com.untangle.feature.notice.data.di

import android.content.Context
import androidx.room.Room
import com.untangle.feature.notice.data.local.NoticeDao
import com.untangle.feature.notice.data.local.NoticeDatabase
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
internal object NoticeDatabaseModule {

    @Provides
    @Singleton
    fun providesNoticeDatabase(@ApplicationContext context: Context): NoticeDatabase =
        Room.databaseBuilder(context, NoticeDatabase::class.java, "untangle_notice.db")
            .addMigrations(NoticeDatabase.MIGRATION_1_2)
            .build()

    @Provides
    fun providesNoticeDao(db: NoticeDatabase): NoticeDao = db.noticeDao()
}
