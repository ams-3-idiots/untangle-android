package com.untangle.feature.chat.domain.model

/**
 * Where the forced onboarding chat left off (#131) — the stage
 * [com.untangle.feature.chat.domain.repository.ChatRepository.onboardingProgress] resolves from the
 * shared user prefs (`onboardingSavedTaskIds`, core:datastore) + Room on every onboarding entry.
 * The transcript is **never** restored for onboarding; the ViewModel rebuilds it from this stage
 * (single reconstruction path — fresh open, re-open and process death all go through here).
 *
 * - [NotStarted]: no saved ids → seed the onboarding greeting and run the brain-dump flow.
 * - [TasksSaved]: the brain-dump picks were saved but the split step wasn't finished → resume
 *   directly at the split question with [TasksSaved.saved] as the pick candidates (ids that no
 *   longer resolve to a live row are dropped; if none survive the stage collapses to [NotStarted]).
 *
 * Feature-local, `internal`.
 */
internal sealed interface OnboardingProgress {

    /** Nothing saved yet — start the onboarding brain dump from the greeting. */
    data object NotStarted : OnboardingProgress

    /** Brain-dump picks were saved ([saved], selection order) — resume at the split question. */
    data class TasksSaved(val saved: List<SavedTodo>) : OnboardingProgress
}
