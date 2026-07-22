package com.untangle.feature.chat.domain.model

/**
 * One todo the user actually saved through the chat flow (#131) — the domain **result** of
 * [com.untangle.feature.chat.domain.repository.ChatRepository.commit], mirroring [CommittedTask]
 * (the write input) with the repository-generated UUID [id] attached. Returned in insertion order
 * (= list order = run order), so presentation can offer the just-saved rows back to the user as the
 * split-pick candidates (BD → "이 중에 더 작게 나눠보고 싶은 일이 있나요?") without re-querying Room.
 *
 * 재방문 진입 판정(#148)이 읽는 오늘의 미완료 할 일도 같은 타입으로 실려 온다
 * ([HomeSnapshot.activeTasks]) — 카드 입장에선 둘 다 "지금 고를 수 있는 것들"이다. Feature-local,
 * `internal`.
 */
internal data class SavedTodo(
    val id: String,
    val title: String,
    val estimatedMinutes: Int?,
)
