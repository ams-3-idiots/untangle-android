package com.untangle.feature.notice.data.local

import android.content.Context
import com.untangle.core.cache.StoreRecovery
import java.io.File
import androidx.test.core.app.ApplicationProvider
import com.google.common.truth.Truth.assertThat
import com.untangle.feature.notice.data.di.NoticeDatabaseModule
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class NoticeDatabaseMigrationTest {

    private val context = ApplicationProvider.getApplicationContext<Context>()
    private var db: NoticeDatabase? = null

    @After
    fun tearDown() {
        db?.close()
        context.deleteDatabase("untangle_notice.db")
    }

    @Test
    fun `version one migration removes fetch history and preserves notices and read status`() = runTest {
        context.openOrCreateDatabase("untangle_notice.db", Context.MODE_PRIVATE, null).use { oldDb ->
            oldDb.execSQL(
                "CREATE TABLE notices (id TEXT NOT NULL PRIMARY KEY, title TEXT NOT NULL, " +
                    "body TEXT NOT NULL, image_url TEXT, created_at_epoch_millis INTEGER NOT NULL, " +
                    "is_personal INTEGER NOT NULL, is_read INTEGER NOT NULL)",
            )
            oldDb.execSQL("CREATE TABLE notice_fetch_state (id INTEGER NOT NULL PRIMARY KEY)")
            oldDb.execSQL("INSERT INTO notice_fetch_state VALUES (0)")
            oldDb.execSQL("INSERT INTO notices VALUES ('notice-1', 'title', 'body', NULL, 1, 0, 1)")
            oldDb.version = 1
        }
        val recovery = StoreRecovery(context.dataDir, File(context.noBackupFilesDir, "notice-test-recovery"))
        recovery.recoverBeforeOpen()
        val migratedDb = NoticeDatabaseModule.providesNoticeDatabase(context, recovery)
        db = migratedDb

        val stored = migratedDb.noticeDao().observeNotices().first().single()

        assertThat(stored).isEqualTo(
            NoticeEntity("notice-1", "title", "body", null, 1L, false, true),
        )
        migratedDb.openHelper.readableDatabase.query(
            "SELECT COUNT(*) FROM sqlite_master WHERE type = 'table' AND name = 'notice_fetch_state'",
        ).use { cursor ->
            assertThat(cursor.moveToFirst()).isTrue()
            assertThat(cursor.getInt(0)).isEqualTo(0)
        }
    }
}
