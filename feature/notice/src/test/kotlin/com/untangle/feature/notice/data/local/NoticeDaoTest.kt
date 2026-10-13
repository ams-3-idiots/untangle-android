package com.untangle.feature.notice.data.local

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.time.Instant

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class NoticeDaoTest {

    private lateinit var db: NoticeDatabase
    private lateinit var dao: NoticeDao

    @Before
    fun setUp() {
        db = Room.inMemoryDatabaseBuilder(
            ApplicationProvider.getApplicationContext<Context>(),
            NoticeDatabase::class.java,
        ).allowMainThreadQueries().build()
        dao = db.noticeDao()
    }

    @After
    fun tearDown() {
        db.close()
    }

    @Test
    fun `first replacement stores notices unread in newest-first order`() = runTest {
        dao.replaceNotices(ACCOUNT_ID, listOf(noticeEntity(OLDER_ID, "2026-10-12T00:00:00Z"), noticeEntity(NEWER_ID, "2026-10-13T00:00:00Z")))

        val notices = dao.observeNotices().first()

        assertThat(notices.map { it.id }).containsExactly(NEWER_ID, OLDER_ID).inOrder()
        assertThat(notices.all { !it.isRead }).isTrue()
    }

    @Test
    fun `replacement preserves read notices and removes missing notices`() = runTest {
        dao.replaceNotices(ACCOUNT_ID, listOf(noticeEntity(OLDER_ID), noticeEntity(NEWER_ID)))
        dao.markRead(OLDER_ID)

        dao.replaceNotices(ACCOUNT_ID, listOf(noticeEntity(OLDER_ID), noticeEntity(ADDED_ID)))

        val notices = dao.observeNotices().first()
        assertThat(notices.map { it.id }).containsExactly(OLDER_ID, ADDED_ID)
        assertThat(notices.single { it.id == OLDER_ID }.isRead).isTrue()
        assertThat(notices.single { it.id == ADDED_ID }.isRead).isFalse()
    }

    @Test
    fun `replacement for a different account does not preserve read state`() = runTest {
        dao.replaceNotices(ACCOUNT_ID, listOf(noticeEntity(OLDER_ID)))
        dao.markRead(OLDER_ID)

        dao.replaceNotices(OTHER_ACCOUNT_ID, listOf(noticeEntity(OLDER_ID)))

        assertThat(dao.observeNotices().first().single().isRead).isFalse()
    }

    @Test
    fun `empty replacement clears notices but keeps fetched marker`() = runTest {
        dao.replaceNotices(ACCOUNT_ID, listOf(noticeEntity(OLDER_ID)))

        dao.replaceNotices(ACCOUNT_ID, emptyList())

        assertThat(dao.observeNotices().first()).isEmpty()
        assertThat(dao.observeHasFetchedNotices().first()).isTrue()
    }

    @Test
    fun `clearing database removes notices and fetched marker`() = runTest {
        dao.replaceNotices(ACCOUNT_ID, listOf(noticeEntity(OLDER_ID)))

        db.clearAllTables()

        assertThat(dao.observeNotices().first()).isEmpty()
        assertThat(dao.observeHasFetchedNotices().first()).isFalse()
    }

    private fun noticeEntity(
        id: String,
        createdAt: String = "2026-10-13T00:00:00Z",
    ) = NoticeEntity(
        id = id,
        title = "title-$id",
        body = "body-$id",
        imageUrl = null,
        createdAtEpochMillis = Instant.parse(createdAt).toEpochMilli(),
        isPersonal = false,
        isRead = false,
    )

    private companion object {
        const val ACCOUNT_ID = "account-a"
        const val OTHER_ACCOUNT_ID = "account-b"
        const val OLDER_ID = "11111111-1111-4111-8111-111111111111"
        const val NEWER_ID = "22222222-2222-4222-8222-222222222222"
        const val ADDED_ID = "33333333-3333-4333-8333-333333333333"
    }
}
