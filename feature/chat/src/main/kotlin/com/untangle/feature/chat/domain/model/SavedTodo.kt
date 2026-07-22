package com.untangle.feature.chat.domain.model

/**
 * One todo the user actually saved through the chat flow (#131) — the domain **result** of
 * [com.untangle.feature.chat.domain.repository.ChatRepository.commit], mirroring [CommittedTask]
 * (the write input) with the repository-generated UUID [id] attached. Returned in insertion order
 * (= list order = run order), so presentation can offer the just-saved rows back to the user as the
 * split-pick candidates (BD → "이 중에 더 작게 나눠보고 싶은 일이 있나요?") without re-querying Room.
 *
 * Also the onboarding resume unit: the saved ids are persisted to prefs
 * (`onboardingSavedTaskIds`) and re-hydrated into [SavedTodo]s by
 * [com.untangle.feature.chat.domain.repository.ChatRepository.onboardingProgress]. Feature-local,
 * `internal`.
 */
internal data class SavedTodo(
    val id: String,
    val title: String,
    val estimatedMinutes: Int?,
)
