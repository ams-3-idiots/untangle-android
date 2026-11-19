package com.untangle.feature.chat.data.repository

import com.google.common.truth.Truth.assertThat
import com.untangle.core.calendar.CalendarEventNotFoundException
import com.untangle.core.calendar.CalendarNotFoundException
import com.untangle.core.calendar.CalendarProviderReader
import com.untangle.core.calendar.CalendarProviderWriter
import com.untangle.core.calendar.CalendarSyncDisabledException
import com.untangle.core.calendar.model.ChangedEvent
import com.untangle.core.calendar.model.DeleteScope
import com.untangle.core.calendar.model.EventKey
import com.untangle.core.calendar.model.ProviderInstance
import com.untangle.core.database.dao.EventDao
import com.untangle.core.database.model.CalendarLinkEntity
import com.untangle.feature.chat.domain.model.DeviceEvent
import com.untangle.feature.chat.domain.model.EventApplyException
import com.untangle.feature.chat.domain.model.EventRef
import com.untangle.feature.chat.domain.model.EventValues
import io.mockk.Runs
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.just
import io.mockk.mockk
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertThrows
import org.junit.Before
import org.junit.Test

class CalendarEventRepositoryImplTest {

    private val eventDao: EventDao = mockk()
    private val reader: CalendarProviderReader = mockk()
    private val writer: CalendarProviderWriter = mockk()
    private val repository = CalendarEventRepositoryImpl(eventDao, reader, writer)

    private val link = CalendarLinkEntity(accountName = "a@b.c", accountType = "com.google", calendarId = 3, calendarSyncId = "s", isWritable = true)
    private val ref = EventRef(10, 1_000)
    private val instance = mockk<ProviderInstance> {
        every { eventId } returns 10
        every { originalStartMillis } returns 1_000
        every { originalEventId } returns 7
        every { beginMillis } returns 1_000
        every { endMillis } returns 2_000
        every { title } returns "회의"
        every { location } returns null
        every { description } returns "메모"
    }

    @Before
    fun setUp() {
        coEvery { eventDao.getLinkedCalendar() } returns link
        coEvery { reader.lookupCalendar(any()) } returns mockk()
        coEvery { reader.lookupEvent(any(), EventKey(10, 1_000, null)) } returns instance
    }

    private fun reasonOf(block: suspend () -> Unit): EventApplyException.Reason =
        assertThrows(EventApplyException::class.java) { runTest { block() } }.reason

    @Test
    fun `lookup reads the device instance of the linked calendar`() = runTest {
        assertThat(repository.lookupEvent(ref)).isEqualTo(DeviceEvent(ref, 7, EventValues(1_000, 2_000, "회의", null, "메모")))
    }

    @Test
    fun `lookup tells a missing link or calendar apart from a missing event`() {
        coEvery { eventDao.getLinkedCalendar() } returns null
        assertThat(reasonOf { repository.lookupEvent(ref) }).isEqualTo(EventApplyException.Reason.CALENDAR_MISSING)

        coEvery { eventDao.getLinkedCalendar() } returns link
        coEvery { reader.lookupCalendar(any()) } returns null
        assertThat(reasonOf { repository.lookupEvent(ref) }).isEqualTo(EventApplyException.Reason.CALENDAR_MISSING)

        coEvery { reader.lookupCalendar(any()) } returns mockk()
        coEvery { reader.lookupEvent(any(), any()) } returns null
        assertThat(reasonOf { repository.lookupEvent(ref) }).isEqualTo(EventApplyException.Reason.EVENT_MISSING)
    }

    @Test
    fun `update writes only the given fields of that occurrence and returns the written row`() = runTest {
        val event = DeviceEvent(ref, 7, EventValues(1_000, 2_000, "회의"))
        coEvery { writer.updateEvent(any(), any()) } returns EventKey(11, 1_000, 7)

        val written = repository.updateEvent(event, EventValues(title = "점심"))

        assertThat(written).isEqualTo(EventRef(11, 1_000))
        coVerify {
            writer.updateEvent(any(), ChangedEvent(key = EventKey(10, 1_000, 7), startMillis = null, endMillis = null, title = "점심", location = null, description = null))
        }
    }

    @Test
    fun `delete removes only that occurrence`() = runTest {
        coEvery { writer.deleteEvent(any(), any(), any()) } just Runs

        repository.deleteEvent(DeviceEvent(ref, 7, EventValues()))

        coVerify { writer.deleteEvent(any(), EventKey(10, 1_000, 7), DeleteScope.OCCURRENCE) }
    }

    @Test
    fun `write failures become apply reasons and a permission failure passes through`() {
        val event = DeviceEvent(ref, null, EventValues())
        listOf(
            CalendarNotFoundException() to EventApplyException.Reason.CALENDAR_MISSING,
            CalendarEventNotFoundException() to EventApplyException.Reason.EVENT_MISSING,
            CalendarSyncDisabledException() to EventApplyException.Reason.SYNC_OFF,
        ).forEach { (error, reason) ->
            coEvery { writer.updateEvent(any(), any()) } throws error
            assertThat(reasonOf { repository.updateEvent(event, EventValues(title = "점심")) }).isEqualTo(reason)
        }

        coEvery { writer.deleteEvent(any(), any(), any()) } throws SecurityException()
        assertThrows(SecurityException::class.java) { runTest { repository.deleteEvent(event) } }
    }
}
