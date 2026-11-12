package com.untangle.core.database.di

import android.content.Context
import androidx.room.Room
import androidx.room.migration.Migration
import androidx.room.withTransaction
import androidx.sqlite.db.SupportSQLiteDatabase
import com.untangle.core.cache.CacheCleaner
import com.untangle.core.common.time.logicalTodayKey
import com.untangle.core.common.time.toPlannedTimeKey
import com.untangle.core.database.TaskDataCleaner
import com.untangle.core.database.TransactionRunner
import com.untangle.core.database.UntangleDatabase
import com.untangle.core.database.dao.EngagementDao
import com.untangle.core.database.dao.EventDao
import com.untangle.core.database.dao.FocusRecordDao
import com.untangle.core.database.dao.FocusRecordUploadStateDao
import com.untangle.core.database.dao.TaskDao
import com.untangle.core.database.dao.TaskSyncStateDao
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import dagger.multibindings.IntoSet
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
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
    fun provideFocusRecordDao(database: UntangleDatabase): FocusRecordDao = database.focusRecordDao()

    @Provides
    fun provideTaskSyncStateDao(database: UntangleDatabase): TaskSyncStateDao = database.taskSyncStateDao()

    @Provides
    fun provideFocusRecordUploadStateDao(database: UntangleDatabase): FocusRecordUploadStateDao =
        database.focusRecordUploadStateDao()

    @Provides
    fun provideEngagementDao(database: UntangleDatabase): EngagementDao = database.engagementDao()

    @Provides
    fun provideEventDao(database: UntangleDatabase): EventDao = database.eventDao()

    @Provides
    fun provideTransactionRunner(database: UntangleDatabase): TransactionRunner =
        object : TransactionRunner {
            override suspend fun <T> run(block: suspend () -> T): T =
                database.withTransaction(block)
        }

    @Provides
    @IntoSet
    fun provideTaskDataCleaner(database: UntangleDatabase): CacheCleaner = TaskDataCleaner(database)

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
    .addMigrations(
        MIGRATION_6_7,
        MIGRATION_7_8,
        MIGRATION_8_9,
        MIGRATION_9_10,
        MIGRATION_10_11,
        MIGRATION_11_12,
        MIGRATION_12_13,
        MIGRATION_13_14,
        MIGRATION_14_15,
        MIGRATION_15_16,
        MIGRATION_16_17,
    )
    .build()

private val MIGRATION_6_7 = object : Migration(6, 7) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE tasks ADD COLUMN remind_at TEXT")
    }
}

private val MIGRATION_7_8 = object : Migration(7, 8) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE tasks ADD COLUMN focused_seconds INTEGER NOT NULL DEFAULT 0")
        // 이미 완료된 행의 완료 시각은 알 수 없다 — 지어내지 않고 null 로 둔다.
        db.execSQL("ALTER TABLE tasks ADD COLUMN completed_at TEXT")
        db.execSQL(
            "CREATE TABLE IF NOT EXISTS `focus_records` (`id` TEXT NOT NULL, " +
                "`task_id` TEXT NOT NULL, `root_task_id` TEXT NOT NULL, " +
                "`started_at` TEXT NOT NULL, `ended_at` TEXT NOT NULL, " +
                "`seconds` INTEGER NOT NULL, `mode` TEXT NOT NULL, " +
                "`session_id` TEXT NOT NULL, `created_at` TEXT NOT NULL, " +
                "PRIMARY KEY(`id`))",
        )
        db.execSQL("CREATE INDEX IF NOT EXISTS `index_focus_records_task_id` ON `focus_records` (`task_id`)")
        db.execSQL(
            "CREATE INDEX IF NOT EXISTS `index_focus_records_root_task_id` ON `focus_records` (`root_task_id`)",
        )
        db.execSQL("CREATE INDEX IF NOT EXISTS `index_focus_records_started_at` ON `focus_records` (`started_at`)")
    }
}

private val MIGRATION_8_9 = object : Migration(8, 9) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL(
            "CREATE TABLE IF NOT EXISTS `task_sync_state` (`task_id` TEXT NOT NULL, " +
                "`measurement_status` TEXT NOT NULL, `last_server_revision` INTEGER, " +
                "`synced_updated_at` TEXT, PRIMARY KEY(`task_id`), " +
                "FOREIGN KEY(`task_id`) REFERENCES `tasks`(`id`) " +
                "ON UPDATE NO ACTION ON DELETE CASCADE )",
        )
        // 이 시점에 있던 행은 계측을 보장할 근거가 없다 — 완료 여부로 가르지 않는다(서버 계약).
        // 상태 행이 없는 행 = 이 마이그레이션 뒤에 생긴 행이라는 판정이 여기서 성립한다.
        db.execSQL(
            "INSERT INTO task_sync_state (task_id, measurement_status) " +
                "SELECT id, 'INSUFFICIENT_DATA' FROM tasks",
        )
        // 부모만 지워진 채 남아 있던 자식에 부모와 같은 삭제 표식을 전파한다. `updated_at`은 건드리지
        // 않는다 — 언제 지워졌는지는 부모가 알고, 전송 여부는 비어 있는 synced_updated_at 이 답한다.
        db.execSQL(
            "UPDATE tasks SET deleted_at = " +
                "(SELECT p.deleted_at FROM tasks p WHERE p.id = tasks.parent_id) " +
                "WHERE parent_id IS NOT NULL AND deleted_at IS NULL " +
                "AND (SELECT p.deleted_at FROM tasks p WHERE p.id = tasks.parent_id) IS NOT NULL",
        )
    }
}

private val MIGRATION_9_10 = object : Migration(9, 10) {
    override fun migrate(db: SupportSQLiteDatabase) {
        // 기존 구간에 확인 행을 만들지 않는다 — 그 구간들도 아직 올라가야 하는 원본이다.
        db.execSQL(
            "CREATE TABLE IF NOT EXISTS `focus_record_upload_state` (`record_id` TEXT NOT NULL, " +
                "`uploaded_at` TEXT NOT NULL, PRIMARY KEY(`record_id`), " +
                "FOREIGN KEY(`record_id`) REFERENCES `focus_records`(`id`) " +
                "ON UPDATE NO ACTION ON DELETE CASCADE )",
        )
    }
}

private val MIGRATION_10_11 = object : Migration(10, 11) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE tasks ADD COLUMN is_sample INTEGER NOT NULL DEFAULT 0")
    }
}

private val MIGRATION_11_12 = object : Migration(11, 12) {
    override fun migrate(db: SupportSQLiteDatabase) {
        // 옛 due_* 는 옮기지 않는다: 옛 AI 경로가 사용자의 의도 없이 채운 값이다.
        db.execSQL("ALTER TABLE tasks ADD COLUMN planned_time TEXT")
        // 보관 복원보다 먼저 돈다: 보관했던 행은 옮기지 않는다.
        db.moveTodayTasksToUndated()
        // updated_at 을 올려야 서버로 올라간다 — 미전송 판정이 synced_updated_at != updated_at 이다.
        db.execSQL(
            "UPDATE tasks SET status = 'active', completed_at = NULL, " +
                "updated_at = strftime('%Y-%m-%dT%H:%M:%fZ','now') " +
                "WHERE parent_id IS NULL AND status = 'archived' AND deleted_at IS NULL",
        )
        db.moveRemindersToPlannedDateTime()
    }
}

// 알림 있는 행은 옮기지 않는다: moveRemindersToPlannedDateTime이 알림의 날짜·시각을 주고, 그것이 읽지 못해 건너뛴 행은 원래 날짜에 남는다.
private fun SupportSQLiteDatabase.moveTodayTasksToUndated() {
    execSQL(
        "UPDATE tasks SET planned_for = NULL, updated_at = strftime('%Y-%m-%dT%H:%M:%fZ','now') " +
            "WHERE parent_id IS NULL AND deleted_at IS NULL AND status = 'active' AND planned_for = ? " +
            "AND planned_time IS NULL AND remind_at IS NULL",
        arrayOf(logicalTodayKey()),
    )
}

private val MIGRATION_12_13 = object : Migration(12, 13) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL(
            "CREATE TABLE IF NOT EXISTS `task_drop_state` (`task_id` TEXT NOT NULL, " +
                "`dropped_at` TEXT NOT NULL, PRIMARY KEY(`task_id`), " +
                "FOREIGN KEY(`task_id`) REFERENCES `tasks`(`id`) " +
                "ON UPDATE NO ACTION ON DELETE CASCADE )",
        )
    }
}

private val MIGRATION_13_14 = object : Migration(13, 14) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("DROP INDEX IF EXISTS `index_tasks_parent_id`")
        db.execSQL("DROP INDEX IF EXISTS `index_tasks_status`")
        db.execSQL("DROP INDEX IF EXISTS `index_tasks_planned_for`")
        db.execSQL(
            "CREATE INDEX IF NOT EXISTS `index_tasks_parent_id_sort_order` ON `tasks` (`parent_id`, `sort_order`)",
        )
        db.execSQL(
            "CREATE INDEX IF NOT EXISTS `index_tasks_parent_id_planned_for` ON `tasks` (`parent_id`, `planned_for`)",
        )
    }
}

private fun SupportSQLiteDatabase.moveRemindersToPlannedDateTime() {
    // status로 가르지 않는다: 시작 시각 없이 알림만 남은 행을 두지 않는다. remind_at은 그대로라 완료·지난 알림이 다시 울리지 않는다.
    val reminders = query(
        "SELECT id, remind_at FROM tasks " +
            "WHERE parent_id IS NULL AND deleted_at IS NULL AND remind_at IS NOT NULL",
    ).use { cursor ->
        buildList { while (cursor.moveToNext()) add(cursor.getString(0) to cursor.getString(1)) }
    }
    for ((id, remindAt) in reminders) {
        // 못 읽는 값은 건너뛴다: 알림 예약(feature:notification)도 같은 Instant.parse로 못 읽어 울리지 않고, 던지면 DB가 열리지 않는다.
        val local = runCatching { Instant.parse(remindAt).atZone(ZoneId.systemDefault()) }.getOrNull() ?: continue
        execSQL(
            "UPDATE tasks SET planned_for = ?, planned_time = ?, " +
                "updated_at = strftime('%Y-%m-%dT%H:%M:%fZ','now') WHERE id = ?",
            arrayOf(
                local.toLocalDate().format(DateTimeFormatter.ISO_LOCAL_DATE),
                local.toLocalTime().toPlannedTimeKey(),
                id,
            ),
        )
    }
}

private val MIGRATION_14_15 = object : Migration(14, 15) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL(
            "CREATE TABLE IF NOT EXISTS `engagement_events` (`event_id` TEXT NOT NULL, `installation_id` TEXT, " +
                "`sequence` INTEGER NOT NULL, `type` TEXT NOT NULL, `occurred_at` TEXT NOT NULL, " +
                "`properties` TEXT NOT NULL, `rejected_reason` TEXT, PRIMARY KEY(`event_id`))",
        )
        db.execSQL(
            "CREATE UNIQUE INDEX IF NOT EXISTS `index_engagement_events_installation_id_sequence` " +
                "ON `engagement_events` (`installation_id`, `sequence`)",
        )
        db.execSQL(
            "CREATE TABLE IF NOT EXISTS `engagement_cursor` (`id` INTEGER NOT NULL, `installation_id` TEXT, " +
                "`next_sequence` INTEGER NOT NULL, `session_id` TEXT, PRIMARY KEY(`id`))",
        )
        db.execSQL(
            "CREATE TABLE IF NOT EXISTS `engagement_activity` (`source` TEXT NOT NULL, " +
                "`kind` TEXT NOT NULL, PRIMARY KEY(`source`))",
        )
    }
}

private val MIGRATION_15_16 = object : Migration(15, 16) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL(
            "CREATE TABLE IF NOT EXISTS `event` (`event_id` INTEGER NOT NULL, `calendar_id` INTEGER NOT NULL, " +
                "`original_start_millis` INTEGER NOT NULL, `begin_millis` INTEGER NOT NULL, " +
                "`end_millis` INTEGER NOT NULL, `is_all_day` INTEGER NOT NULL, `time_zone` TEXT, " +
                "`original_event_id` INTEGER, `ical_uid` TEXT, `sync_id` TEXT, `original_sync_id` TEXT, `title` TEXT, " +
                "`location` TEXT, `description` TEXT, `rrule` TEXT, `content_hash` INTEGER NOT NULL, " +
                "PRIMARY KEY(`event_id`, `original_start_millis`))",
        )
        db.execSQL(
            "CREATE INDEX IF NOT EXISTS `index_event_begin_millis_end_millis` ON `event` (`begin_millis`, `end_millis`)",
        )
        db.execSQL(
            "CREATE TABLE IF NOT EXISTS `event_sync_state` (`id` INTEGER NOT NULL, " +
                "`range_start_millis` INTEGER NOT NULL, `range_end_millis` INTEGER NOT NULL, " +
                "`range_time_zone` TEXT NOT NULL, `calendar_color` INTEGER, `full_hash` INTEGER NOT NULL, " +
                "PRIMARY KEY(`id`))",
        )
        db.execSQL(
            "CREATE TABLE IF NOT EXISTS `calendar_link` (`id` INTEGER NOT NULL, `account_name` TEXT NOT NULL, " +
                "`account_type` TEXT NOT NULL, `calendar_id` INTEGER NOT NULL, `calendar_sync_id` TEXT, " +
                "PRIMARY KEY(`id`))",
        )
    }
}

private val MIGRATION_16_17 = object : Migration(16, 17) {
    override fun migrate(db: SupportSQLiteDatabase) {
        // 쓸 수 있는지 모르는 옛 연결은 다시 저장할 때까지 쓰지 않는다.
        db.execSQL("ALTER TABLE `calendar_link` ADD COLUMN `is_writable` INTEGER NOT NULL DEFAULT 0")
        db.execSQL("ALTER TABLE `event` ADD COLUMN `is_retained` INTEGER NOT NULL DEFAULT 0")
        db.execSQL("ALTER TABLE `event` ADD COLUMN `retained_color` INTEGER")
    }
}
