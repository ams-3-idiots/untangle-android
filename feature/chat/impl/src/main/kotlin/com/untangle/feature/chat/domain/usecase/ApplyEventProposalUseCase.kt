package com.untangle.feature.chat.domain.usecase

import com.untangle.feature.chat.domain.model.EventApplyResult
import com.untangle.feature.chat.domain.model.EventProposal
import com.untangle.feature.chat.domain.model.EventProposalType
import com.untangle.feature.chat.domain.model.differingFields
import com.untangle.feature.chat.domain.repository.CalendarEventRepository
import javax.inject.Inject

/**
 * [적용]마다 기기의 지금 값을 다시 읽는다. 카드가 뜬 뒤 사용자가 그 일정을 끌어 옮겼을 수 있다. 일정을 찾지 못하면 쓰지 않고
 * 던지며 새로 만들지 않는다. [confirmed]는 사용자가 차이를 보고 "그래도 적용"을 고른 것이다.
 */
internal class ApplyEventProposalUseCase @Inject constructor(
    private val calendarEventRepository: CalendarEventRepository,
) {
    suspend operator fun invoke(proposal: EventProposal, confirmed: Boolean): EventApplyResult {
        if (calendarEventRepository.isLinkedCalendarWritable() == false) return EventApplyResult.ReadOnly
        val current = calendarEventRepository.lookupEvent(proposal.target)
        return when (proposal.type) {
            EventProposalType.UPDATE_EVENT -> {
                if (!confirmed && current.values.differingFields(proposal.seen).isNotEmpty()) {
                    return EventApplyResult.NeedsConfirm(current.values)
                }
                EventApplyResult.Applied(calendarEventRepository.updateEvent(current, proposal.changes))
            }
            EventProposalType.DELETE_EVENT -> {
                calendarEventRepository.deleteEvent(current)
                EventApplyResult.Applied(current.ref)
            }
        }
    }
}
