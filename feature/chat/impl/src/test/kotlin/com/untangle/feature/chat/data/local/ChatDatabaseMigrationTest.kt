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

        dao.upsertProposalResult(ChatProposalResultEntity("pr-1", "accepted", "applied", "t1", null))

        assertThat(dao.proposalResults()).containsExactly(ChatProposalResultEntity("pr-1", "accepted", "applied", "t1", null))
        migratedDb.openHelper.readableDatabase.query("SELECT message_id FROM chat_messages").use { cursor ->
            assertThat(cursor.moveToFirst()).isTrue()
            assertThat(cursor.getString(0)).isEqualTo("m1")
        }
    }
}
