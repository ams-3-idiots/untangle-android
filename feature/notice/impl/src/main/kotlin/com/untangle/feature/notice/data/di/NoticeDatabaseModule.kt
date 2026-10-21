package com.untangle.feature.notice.data.di

import android.content.Context
import com.untangle.core.cache.CacheCleaner
import com.untangle.core.cache.StoreRecovery
import com.untangle.feature.notice.data.local.NoticeStorageCleaner
import dagger.multibindings.IntoSet
import java.io.File
import androidx.room.RoomDatabase
import androidx.sqlite.db.SupportSQLiteDatabase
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
    fun providesNoticeDatabase(
        @ApplicationContext context: Context,
        recovery: StoreRecovery,
    ): NoticeDatabase =
        Room.databaseBuilder(context, NoticeDatabase::class.java, DATABASE_NAME)
            .addCallback(object : RoomDatabase.Callback() {
                override fun onOpen(db: SupportSQLiteDatabase) {
                    recovery.throwIfResetFailed(context.getDatabasePath(DATABASE_NAME))
                }
            })
            .addMigrations(NoticeDatabase.MIGRATION_1_2)
            .build()

    @Provides
    fun providesNoticeDao(db: NoticeDatabase): NoticeDao = db.noticeDao()
    @Provides
    @IntoSet
    fun provideCacheCleaner(
        @ApplicationContext context: Context,
        impl: NoticeStorageCleaner,
        recovery: StoreRecovery,
    ): CacheCleaner = recovery.cleaner(
        DATABASE_NAME,
        listOf("", "-wal", "-shm", "-journal").map { File(context.getDatabasePath(DATABASE_NAME).path + it) },
        impl,
    )

    private const val DATABASE_NAME = "untangle_notice.db"

}
