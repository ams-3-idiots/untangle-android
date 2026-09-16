package com.untangle.core.database.di

import android.content.Context
import androidx.room.Room
import androidx.room.migration.Migration
import androidx.room.withTransaction
import androidx.sqlite.db.SupportSQLiteDatabase
import com.untangle.core.database.TransactionRunner
import com.untangle.core.database.UntangleDatabase
import com.untangle.core.database.dao.TaskDao
import com.untangle.core.database.dao.TimerSessionDao
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
internal object DatabaseModule {

    @Provides
    @Singleton
    fun provideUntangleDatabase(
        @ApplicationContext context: Context,
    ): UntangleDatabase = buildUntangleDatabase(context, DATABASE_NAME)

    @Provides
    fun provideTaskDao(database: UntangleDatabase): TaskDao = database.taskDao()

    @Provides
    fun provideTimerSessionDao(database: UntangleDatabase): TimerSessionDao = database.timerSessionDao()

    @Provides
    fun provideTransactionRunner(database: UntangleDatabase): TransactionRunner =
        object : TransactionRunner {
            override suspend fun <T> run(block: suspend () -> T): T =
                database.withTransaction(block)
        }

    private const val DATABASE_NAME = "untangle-database"
}

/**
 * 파괴적 재생성은 **출시 전 스키마(1..5)에서만** 허용한다 — 그 버전을 가진 설치는 내부 테스터뿐이라
 * 행에 보존 가치가 없다. version 6부터 `tasks`는 사용자 데이터의 유일한 사본이라(todo offline-only +
 * Auto Backup 차단) 조용히 지워지면 되돌릴 곳이 없다. 그래서 마이그레이션 없이 version을 올리면
 * `IllegalStateException`으로 **크게 실패**한다 — 6 이상 bump는 `Migration`을 함께 실어야 한다.
 * 스키마 json은 `exportSchema = true`로 `schemas/`에 커밋된다.
 */
internal fun buildUntangleDatabase(
    context: Context,
    name: String,
): UntangleDatabase = Room.databaseBuilder(
    context,
    UntangleDatabase::class.java,
    name,
)
    .fallbackToDestructiveMigrationFrom(dropAllTables = true, 1, 2, 3, 4, 5)
    .addMigrations(MIGRATION_6_7, MIGRATION_7_8)
    .build()

private val MIGRATION_6_7 = object : Migration(6, 7) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE tasks ADD COLUMN remind_at TEXT")
    }
}

private val MIGRATION_7_8 = object : Migration(7, 8) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL(
            "CREATE TABLE IF NOT EXISTS `timer_session` (`id` INTEGER NOT NULL, `session_id` TEXT NOT NULL, " +
                "`task_id` TEXT NOT NULL, `mode` TEXT NOT NULL, `ends_at` TEXT NOT NULL, `paused_at` TEXT, " +
                "`started_at` TEXT NOT NULL, `planned_seconds` INTEGER, PRIMARY KEY(`id`))",
        )
    }
}
