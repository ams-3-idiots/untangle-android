package com.untangle.app

import androidx.lifecycle.SavedStateHandle
import com.google.common.truth.Truth.assertThat
import org.junit.Test

class PendingExternalEntryStateTest {

    @Test
    fun newestEntry_replacesThePreviousOne() {
        val state = PendingExternalEntryState(SavedStateHandle())

        state.replace("untangle-widget://add")
        state.replace("untangle-reminder://task/new")

        assertThat(state.uri.value).isEqualTo("untangle-reminder://task/new")
    }

    @Test
    fun pendingEntry_survivesARecreatedOwner() {
        val handle = SavedStateHandle()
        PendingExternalEntryState(handle).replace("untangle-widget://task/a")

        val recreated = PendingExternalEntryState(handle)

        assertThat(recreated.uri.value).isEqualTo("untangle-widget://task/a")
    }

    @Test
    fun anOlderConsumer_cannotClearANewerEntry() {
        val state = PendingExternalEntryState(SavedStateHandle())
        state.replace("untangle-widget://add")
        state.replace("untangle-reminder://task/new")

        state.consume("untangle-widget://add")

        assertThat(state.uri.value).isEqualTo("untangle-reminder://task/new")
    }
}
