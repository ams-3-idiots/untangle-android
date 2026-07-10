package com.untangle.feature.todo.presentation.archive

import androidx.navigation3.runtime.NavKey
import com.untangle.core.common.base.BaseContract
import com.untangle.feature.todo.domain.model.todo.Todo

/**
 * MVI contract for the 보관함 (archive) page (#99) — State / Intent / Event / one-shot SideEffect in
 * one file. A back-stack destination reached from the home header hamburger; it lists the archived
 * tasks and restores them back to the active list. Stays `internal` (vertical slice); only
 * [com.untangle.feature.todo.ArchiveRoute] is public.
 */
internal interface ArchiveContract {

    /**
     * @param archived the archived tasks (title-only cards), in sibling run order.
     * @param isLoading true until the first Room emission arrives.
     */
    data class State(
        val archived: List<Todo> = emptyList(),
        val isLoading: Boolean = true,
    ) : BaseContract.State {

        /** True when nothing is archived (drives the empty state). */
        val isEmpty: Boolean get() = archived.isEmpty()
    }

    /** User inputs for the archive page. */
    sealed interface Intent : BaseContract.Intent {

        /** An archived card tapped — restore it to the active list (REQ-ED-3, persisted). */
        data class Restore(val todo: Todo) : Intent

        /** Back arrow tapped — return to home. */
        data object Back : Intent
    }

    /** Reducer events — the facts [ArchiveViewModel.reduce] turns into the next [State]. */
    sealed interface Event : BaseContract.ReducerEvent {

        /** A fresh archived list arrived from Room (the SSOT Flow re-emitted). */
        data class Loaded(val archived: List<Todo>) : Event
    }

    /** One-shot effects collected once by the Route. */
    sealed interface SideEffect : BaseContract.SideEffect {

        /** Ask the host to navigate (carries a neutral core:navigation [NavKey]). */
        data class Navigate(val key: NavKey) : SideEffect

        /** One-shot user notice (snackbar) — the restore confirmation. */
        data class ShowMessage(val message: String) : SideEffect
    }
}
