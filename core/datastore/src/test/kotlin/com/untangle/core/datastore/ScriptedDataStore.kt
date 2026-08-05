package com.untangle.core.datastore

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import java.io.IOException
import java.util.concurrent.atomic.AtomicInteger

/**
 * A [DataStore] whose reads are scripted **per collection attempt**, the way the real store
 * behaves: `data` is cold, so a retry re-reads the file and can succeed where the previous read
 * threw. Attempt N collects `attempts[N]`; the last entry repeats for any further attempt.
 *
 * Needed because a file-backed store cannot be made to fail a read on demand — and the failure
 * path is exactly the contract under test.
 */
internal class ScriptedDataStore(private val attempts: List<Flow<Preferences>>) : DataStore<Preferences> {

    private val attempt = AtomicInteger()

    /** How many times the store has been read — pins that a retry actually re-collects. */
    val attemptCount: Int get() = attempt.get()

    override val data: Flow<Preferences> = flow {
        emitAll(attempts[attempt.getAndIncrement().coerceAtMost(attempts.lastIndex)])
    }

    override suspend fun updateData(transform: suspend (Preferences) -> Preferences): Preferences =
        error("ScriptedDataStore is read-only")
}

/** A read that fails the way a corrupt/unreadable prefs file does. */
internal fun failingRead(cause: Throwable = IOException("read failed")): Flow<Preferences> =
    flow { throw cause }

/** A read that neither emits nor completes — keeps a Turbine window open after a degrade. */
internal fun hangingRead(): Flow<Preferences> = flow { awaitCancellation() }
