package com.untangle.core.datastore.di

import androidx.datastore.core.CorruptionException
import androidx.datastore.preferences.core.PreferencesSerializer
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.preferencesOf
import androidx.datastore.preferences.core.stringPreferencesKey
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.test.runTest
import okio.Buffer
import okio.BufferedSource
import okio.Source
import okio.Timeout
import okio.buffer
import org.junit.Test
import java.io.IOException

class DataStoreModuleTest {

    @Test
    fun corruptBytes_areReplacedWithEmptyPreferences() = runTest {
        val corruption = corruptionFrom(Buffer().write(ByteArray(32) { 0xFF.toByte() }))

        assertThat(corruption.cause?.cause).isNull()
        assertThat(DataStoreModule.replaceCorruptedStore().handleCorruption(corruption))
            .isEqualTo(emptyPreferences())
    }

    @Test
    fun corruptBytes_useTheOwnersSafeReplacement() = runTest {
        val replacement = preferencesOf(booleanPreferencesKey("sessionRecordingEnabled") to false)
        val corruption = corruptionFrom(Buffer().write(ByteArray(32) { 0xFF.toByte() }))

        assertThat(DataStoreModule.replaceCorruptedStore(replacement).handleCorruption(corruption))
            .isEqualTo(replacement)
    }

    @Test
    fun ioErrorDuringParsing_isRethrownInsteadOfWipingTheFile() = runTest {
        val ioError = IOException("disk read failed")
        val corruption = corruptionFrom(failingAfterPrefixOf(validBytes(), ioError))

        assertThat(corruption.cause?.cause).isSameInstanceAs(ioError)
        val thrown = runCatching { DataStoreModule.replaceCorruptedStore().handleCorruption(corruption) }
            .exceptionOrNull()
        assertThat(thrown).isSameInstanceAs(corruption)
    }

    private suspend fun validBytes(): ByteArray {
        val sink = Buffer()
        PreferencesSerializer.writeTo(preferencesOf(stringPreferencesKey("marker") to "a".repeat(64)), sink)
        return sink.readByteArray()
    }

    private fun failingAfterPrefixOf(bytes: ByteArray, error: IOException): BufferedSource =
        object : Source {
            private var served = false

            override fun read(sink: Buffer, byteCount: Long): Long {
                if (served) throw error
                served = true
                sink.write(bytes, 0, bytes.size / 2)
                return (bytes.size / 2).toLong()
            }

            override fun timeout() = Timeout.NONE

            override fun close() = Unit
        }.buffer()

    private suspend fun corruptionFrom(source: BufferedSource): CorruptionException =
        runCatching { PreferencesSerializer.readFrom(source) }.exceptionOrNull() as CorruptionException
}
