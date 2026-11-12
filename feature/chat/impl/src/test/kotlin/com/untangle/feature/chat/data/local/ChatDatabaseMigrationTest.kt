package com.untangle.feature.chat.data.local

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.google.common.truth.Truth.assertThat
import com.untangle.feature.chat.data.di.ChatDatabaseModule
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class ChatDatabaseMigrationTest {

    private val context = ApplicationProvider.getApplicationContext<Context>()
    private var db: ChatDatabase? = null

    @After
    fun tearDown() {
        db?.close()
        context.deleteDatabase("untangle_chat.db")
    }

    @Test
    fun `version two migration keeps conversations and adds the proposal result table`() = runTest {
        context.openOrCreateDatabase("untangle_chat.db", Context.MODE_PRIVATE, null).use { oldDb ->
            oldDb.execSQL(
                "CREATE TABLE IF NOT EXISTS `chat_pointer` (`kind` INTEGER NOT NULL, `conversation_id` TEXT NOT NULL, " +
                    "`server_session_id` TEXT, `turn_seq` INTEGER NOT NULL, PRIMARY KEY(`kind`))",
            )
            oldDb.execSQL(
                "CREATE TABLE IF NOT EXISTS `chat_messages` (`conversation_id` TEXT NOT NULL, `seq` INTEGER NOT NULL, " +
                    "`message_id` TEXT NOT NULL, `payload` TEXT NOT NULL, PRIMARY KEY(`conversation_id`, `seq`))",
            )
            oldDb.execSQL(
                "CREATE INDEX IF NOT EXISTS `index_chat_messages_conversation_id_message_id` " +
                    "ON `chat_messages` (`conversation_id`, `message_id`)",
            )
            oldDb.execSQL("INSERT INTO chat_messages VALUES ('c1', 0, 'm1', '{}')")
            oldDb.version = 2
        }
        val migratedDb = ChatDatabaseModule.providesChatDatabase(context)
        db = migratedDb
        val dao = migratedDb.conversationDao()

        val result = ChatProposalResultEntity("pr-1", "s1", "accepted", "applied", "t1", null)
        dao.upsertProposalResult(result)

        assertThat(dao.proposalResults("s1")).containsExactly(result)
        migratedDb.openHelper.readableDatabase.query("SELECT message_id FROM chat_messages").use { cursor ->
            assertThat(cursor.moveToFirst()).isTrue()
            assertThat(cursor.getString(0)).isEqualTo("m1")
        }
    }

    @Test
    fun `version three migration keeps proposal results and adds the applied event columns`() = runTest {
        context.openOrCreateDatabase("untangle_chat.db", Context.MODE_PRIVATE, null).use { oldDb ->
            oldDb.execSQL(
                "CREATE TABLE IF NOT EXISTS `chat_pointer` (`kind` INTEGER NOT NULL, `conversation_id` TEXT NOT NULL, " +
                    "`server_session_id` TEXT, `turn_seq` INTEGER NOT NULL, PRIMARY KEY(`kind`))",
            )
            oldDb.execSQL(
                "CREATE TABLE IF NOT EXISTS `chat_messages` (`conversation_id` TEXT NOT NULL, `seq` INTEGER NOT NULL, " +
                    "`message_id` TEXT NOT NULL, `payload` TEXT NOT NULL, PRIMARY KEY(`conversation_id`, `seq`))",
            )
            oldDb.execSQL(
                "CREATE INDEX IF NOT EXISTS `index_chat_messages_conversation_id_message_id` " +
                    "ON `chat_messages` (`conversation_id`, `message_id`)",
            )
            oldDb.execSQL(
                "CREATE TABLE IF NOT EXISTS `chat_proposal_results` (`proposal_id` TEXT NOT NULL, " +
                    "`session_id` TEXT NOT NULL, `decision` TEXT NOT NULL, `apply_status` TEXT, `applied_item_id` TEXT, " +
                    "`apply_error_code` TEXT, PRIMARY KEY(`proposal_id`))",
            )
            oldDb.execSQL("INSERT INTO chat_proposal_results VALUES ('pr-1', 's1', 'rejected', NULL, NULL, NULL)")
            oldDb.version = 3
        }
        val migratedDb = ChatDatabaseModule.providesChatDatabase(context)
        db = migratedDb
        val dao = migratedDb.conversationDao()

        val applied = ChatProposalResultEntity("e-1", "s1", "accepted", "applied", null, null, 10, 1_000)
        dao.upsertProposalResult(applied)

        assertThat(dao.proposalResults("s1")).containsExactly(
            ChatProposalResultEntity("pr-1", "s1", "rejected", null, null, null),
            applied,
        )
    }
}
