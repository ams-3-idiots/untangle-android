package com.untangle.core.calendar.model

sealed interface CalendarCommand {
    val info: CalendarInfo
    val key: EventKey

    data class Update(override val info: CalendarInfo, val change: ChangedEvent) : CalendarCommand {
        override val key get() = change.key
    }

    data class Delete(override val info: CalendarInfo, override val key: EventKey, val scope: DeleteScope) : CalendarCommand
}

data class PendingCommand(val id: Long, val command: CalendarCommand)

data class CalendarCommandFailure(val pending: PendingCommand, val cause: Exception)
