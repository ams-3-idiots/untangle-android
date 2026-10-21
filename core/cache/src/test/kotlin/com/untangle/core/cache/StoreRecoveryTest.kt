package com.untangle.core.cache

import com.google.common.truth.Truth.assertThat
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.mockk
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.test.runTest
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.Assert.assertThrows
import org.junit.rules.TemporaryFolder
import java.io.DataOutputStream
import java.io.File
import java.io.IOException
import java.nio.file.Files
import java.security.MessageDigest

class StoreRecoveryTest {
    @get:Rule
    val temporaryFolder = TemporaryFolder()

    private lateinit var data: File
    private lateinit var journal: File

    @Before
    fun setUp() {
        data = temporaryFolder.newFolder("data")
        journal = File(data, "no_backup/recovery")
    }

    @Test
    fun `empty journal has no pending cleanup`() {
        val recovery = recovery()

        recovery.recoverBeforeOpen()
        recovery.completeSessionCleanup()

        assertThat(recovery.hasPendingSessionCleanup()).isFalse()
    }

    @Test
    fun `intent is committed before delegate and successful clear removes it`() = runTest {
        val file = file("databases/store.db", "private contents")
        val recovery = recovery()
        val delegate = mockk<CacheCleaner>()
        coEvery { delegate.clear() } coAnswers {
            assertThat(recovery.hasPendingSessionCleanup()).isTrue()
            val markers = journal.listFiles().orEmpty().toList()
            assertThat(markers).hasSize(1)
            val content = markers.single().readText()
            assertThat(content).contains("databases/store.db")
            assertThat(content).doesNotContain(data.absolutePath)
            assertThat(content).doesNotContain("private contents")
        }

        recovery.cleaner("store", listOf(file), delegate).clear()

        assertThat(journal.listFiles().orEmpty().toList()).isEmpty()
        assertThat(recovery.hasPendingSessionCleanup()).isFalse()
        recovery().recoverBeforeOpen()
        assertThat(file.readText()).isEqualTo("private contents")
    }

    @Test
    fun `new instance resets only failed store including explicit database sidecars`() = runTest {
        val failed = listOf("", "-wal", "-shm", "-journal").map { file("databases/failed.db$it") }
        val healthy = file("databases/healthy.db")
        val recovery = recovery()
        recovery.recoverBeforeOpen()
        failClear(recovery, failed)
        recovery.cleaner("healthy", listOf(healthy), mockk(relaxed = true)).clear()

        assertThat(failed.all { it.exists() }).isTrue()
        val restarted = recovery()
        restarted.recoverBeforeOpen()

        assertThat(failed.none { it.exists() }).isTrue()
        assertThat(healthy.exists()).isTrue()
        assertThat(restarted.hasPendingSessionCleanup()).isFalse()
        restarted.throwIfResetFailed(failed.first())
    }

    @Test
    fun `preferences main and temporary file are reset and missing files are accepted`() = runTest {
        val main = file("files/datastore/user.preferences_pb")
        val temporary = file("files/datastore/user.preferences_pb.tmp")
        failClear(recovery(), listOf(main, temporary, File(data, "missing")))

        val restarted = recovery()
        restarted.recoverBeforeOpen()

        assertThat(main.exists()).isFalse()
        assertThat(temporary.exists()).isFalse()
        assertThat(restarted.hasPendingSessionCleanup()).isFalse()
    }

    @Test
    fun `second startup call never deletes newly written files`() = runTest {
        val file = file("store")
        failClear(recovery(), listOf(file))
        val restarted = recovery()
        restarted.recoverBeforeOpen()
        assertThat(file.exists()).isFalse()
        file.writeText("new session")

        restarted.recoverBeforeOpen()
        recovery().recoverBeforeOpen()

        assertThat(file.readText()).isEqualTo("new session")
    }

    @Test
    fun `second startup call does not process runtime failures`() = runTest {
        val file = file("store")
        val recovery = recovery()
        recovery.recoverBeforeOpen()
        failClear(recovery, listOf(file))

        recovery.recoverBeforeOpen()

        assertThat(file.exists()).isTrue()
        assertThat(recovery.hasPendingSessionCleanup()).isTrue()
        recovery.throwIfResetFailed(file)
    }

    @Test
    fun `same process cleaner retry does not physically delete files`() = runTest {
        val file = file("store")
        val recovery = recovery()
        recovery.recoverBeforeOpen()
        val delegate = mockk<CacheCleaner>()
        coEvery { delegate.clear() } throws IOException("clear failed")
        val cleaner = recovery.cleaner("store", listOf(file), delegate)
        assertThat(runCatching { cleaner.clear() }.exceptionOrNull()).isInstanceOf(IOException::class.java)
        coEvery { delegate.clear() } coAnswers { assertThat(file.exists()).isTrue() }

        cleaner.clear()

        assertThat(file.exists()).isTrue()
        assertThat(recovery.hasPendingSessionCleanup()).isFalse()
    }

    @Test
    fun `interrupted session remains pending until orchestrator completes normal cleanup`() = runTest {
        val unmarked = file("unmarked")
        recovery().beginSessionCleanup()
        val restarted = recovery()

        restarted.recoverBeforeOpen()

        assertThat(restarted.hasPendingSessionCleanup()).isTrue()
        assertThat(unmarked.exists()).isTrue()
        restarted.cleaner("unmarked", listOf(unmarked), mockk(relaxed = true)).clear()
        assertThat(restarted.hasPendingSessionCleanup()).isTrue()
        restarted.completeSessionCleanup()
        assertThat(restarted.hasPendingSessionCleanup()).isFalse()
    }

    @Test
    fun `session completion refuses pending store and retains session marker`() = runTest {
        val recovery = recovery()
        recovery.beginSessionCleanup()
        failClear(recovery, listOf(file("store")))

        assertThrows(IOException::class.java) { recovery.completeSessionCleanup() }

        assertThat(File(journal, "session.pending").exists()).isTrue()
        val restarted = recovery()
        restarted.recoverBeforeOpen()
        assertThat(restarted.hasPendingSessionCleanup()).isTrue()
        restarted.completeSessionCleanup()
        assertThat(restarted.hasPendingSessionCleanup()).isFalse()
    }

    @Test
    fun `nonempty directory failure is retained gates only failed store and repairs on restart`() = runTest {
        val blocked = File(data, "blocked").apply { mkdirs() }
        val child = file("blocked/child")
        val sidecar = file("blocked-wal")
        val healthy = file("healthy")
        failClear(recovery(), listOf(blocked, sidecar))
        val restarted = recovery()

        restarted.recoverBeforeOpen()

        assertThat(child.exists()).isTrue()
        assertThat(restarted.hasPendingSessionCleanup()).isTrue()
        val accessFailure = assertThrows(StoreResetException::class.java) { restarted.throwIfResetFailed(blocked) }
        assertThrows(StoreResetException::class.java) { restarted.throwIfResetFailed(sidecar) }
        restarted.throwIfResetFailed(healthy)
        val completionFailure = assertThrows(IOException::class.java) { restarted.completeSessionCleanup() }
        assertThat(accessFailure).hasMessageThat().isEqualTo("Store reset is pending until next process")
        assertThat(accessFailure.cause).isSameInstanceAs(completionFailure)
        val delegate = mockk<CacheCleaner>(relaxed = true)
        val cleaner = restarted.cleaner("store", listOf(blocked, sidecar), delegate)
        assertThat(runCatching { cleaner.clear() }.exceptionOrNull()).isInstanceOf(StoreResetException::class.java)
        coVerify(exactly = 0) { delegate.clear() }
        assertThat(journal.listFiles().orEmpty().toList()).hasSize(1)
        child.delete()
        restarted.recoverBeforeOpen()
        assertThat(blocked.exists()).isTrue()
        assertThrows(StoreResetException::class.java) { restarted.throwIfResetFailed(blocked) }

        val repaired = recovery()
        repaired.recoverBeforeOpen()

        assertThat(blocked.exists()).isFalse()
        assertThat(sidecar.exists()).isFalse()
        assertThat(healthy.exists()).isTrue()
        repaired.throwIfResetFailed(blocked)
        assertThat(repaired.hasPendingSessionCleanup()).isFalse()
    }

    @Test
    fun `partial deletion can be retried with missing files on next boot`() = runTest {
        val first = file("first")
        val blocked = File(data, "blocked").apply { mkdirs() }
        val child = file("blocked/child")
        failClear(recovery(), listOf(first, blocked))
        val restarted = recovery()
        restarted.recoverBeforeOpen()

        assertThat(first.exists()).isFalse()
        assertThat(child.exists()).isTrue()
        assertThrows(StoreResetException::class.java) { restarted.throwIfResetFailed(first) }
        child.delete()
        val repaired = recovery()
        repaired.recoverBeforeOpen()

        assertThat(repaired.hasPendingSessionCleanup()).isFalse()
    }

    @Test
    fun `malformed marker remains and gates all account files without blocking other resets`() = runTest {
        val failed = file("failed")
        val unmarked = file("unmarked")
        failClear(recovery(), listOf(failed))
        val corrupt = File(journal, "corrupt.pending").apply { writeText("broken") }
        val restarted = recovery()

        restarted.recoverBeforeOpen()

        assertThat(failed.exists()).isFalse()
        assertThat(unmarked.exists()).isTrue()
        assertThat(corrupt.exists()).isTrue()
        assertThrows(StoreResetException::class.java) { restarted.throwIfResetFailed(unmarked) }
        assertThrows(IOException::class.java) { restarted.completeSessionCleanup() }
        corrupt.delete()
        assertThat(restarted.hasPendingSessionCleanup()).isTrue()
        assertThrows(StoreResetException::class.java) { restarted.throwIfResetFailed(unmarked) }
        val repaired = recovery()
        repaired.recoverBeforeOpen()
        repaired.throwIfResetFailed(unmarked)
        assertThat(repaired.hasPendingSessionCleanup()).isFalse()
    }

    @Test
    fun `unreadable journal gates all files and does not throw during startup`() {
        journal.parentFile.mkdirs()
        journal.writeText("not a directory")
        val file = file("unmarked")
        val recovery = recovery()

        recovery.recoverBeforeOpen()

        assertThat(recovery.hasPendingSessionCleanup()).isTrue()
        val failure = assertThrows(StoreResetException::class.java) { recovery.throwIfResetFailed(file) }
        assertThat(failure.cause).isInstanceOf(IOException::class.java)
        assertThrows(IOException::class.java) { recovery.completeSessionCleanup() }
        assertThat(file.exists()).isTrue()
    }

    @Test
    fun `journal failure after boot is pending but does not create boot access failure`() {
        val recovery = recovery()
        recovery.recoverBeforeOpen()
        journal.parentFile.mkdirs()
        journal.writeText("not a directory")

        assertThat(recovery.hasPendingSessionCleanup()).isTrue()
        recovery.throwIfResetFailed(File(data, "store"))
        assertThrows(IOException::class.java) { recovery.completeSessionCleanup() }
    }

    @Test
    fun `valid and partial orphan temporary files are never committed intents`() = runTest {
        val file = file("store")
        failClear(recovery(), listOf(file))
        val marker = journal.listFiles().orEmpty().single()
        marker.renameTo(File(journal, "${marker.name}.123.tmp"))
        File(journal, "session.pending.123.tmp").writeText("partial session")
        File(journal, "${marker.name}.456.tmp").writeText("partial store")
        val recovery = recovery()

        recovery.recoverBeforeOpen()

        assertThat(file.exists()).isTrue()
        recovery.throwIfResetFailed(file)
        assertThat(recovery.hasPendingSessionCleanup()).isFalse()
        recovery.beginSessionCleanup()
        recovery.completeSessionCleanup()
        assertThat(recovery.hasPendingSessionCleanup()).isFalse()
    }

    @Test
    fun `invalid relative paths reject the entire marker before any deletion`() {
        val kept = file("kept")
        val outside = temporaryFolder.newFile("outside")
        val invalidPaths = listOf(
            "../outside", outside.absolutePath, "no_backup/recovery/session.pending", ".", "",
            "../data-other/store", "kept\u0000suffix",
        )
        for (invalid in invalidPaths) {
            writeMarker(listOf("kept", invalid))
            val recovery = recovery()

            recovery.recoverBeforeOpen()

            assertThat(kept.exists()).isTrue()
            assertThat(outside.exists()).isTrue()
            assertThat(recovery.hasPendingSessionCleanup()).isTrue()
            assertThrows(StoreResetException::class.java) { recovery.throwIfResetFailed(kept) }
        }
    }

    @Test
    fun `symlink to outside data directory is not a valid deletion target`() {
        val outside = temporaryFolder.newFile("outside")
        val link = File(data, "link")
        Files.createSymbolicLink(link.toPath(), outside.toPath())
        writeMarker(listOf("link"))
        val recovery = recovery()

        recovery.recoverBeforeOpen()

        assertThat(outside.exists()).isTrue()
        assertThat(Files.isSymbolicLink(link.toPath())).isTrue()
        assertThat(recovery.hasPendingSessionCleanup()).isTrue()
    }

    @Test
    fun `symlink to recovery directory is not a valid deletion target`() {
        journal.mkdirs()
        val session = File(journal, "session.pending").apply { writeText("session") }
        Files.createSymbolicLink(File(data, "alias").toPath(), journal.toPath())
        writeMarker(listOf("alias/session.pending"))
        val recovery = recovery()

        recovery.recoverBeforeOpen()

        assertThat(session.exists()).isTrue()
        assertThat(recovery.hasPendingSessionCleanup()).isTrue()
    }

    @Test
    fun `marker identity mismatch and trailing bytes do not delete data`() {
        val file = file("store")
        val marker = writeMarker(listOf("store"))
        val renamed = File(journal, "wrong.pending")
        marker.renameTo(renamed)
        recovery().recoverBeforeOpen()
        assertThat(file.exists()).isTrue()
        renamed.delete()
        writeMarker(listOf("store")).appendBytes(byteArrayOf(1))

        recovery().recoverBeforeOpen()

        assertThat(file.exists()).isTrue()
    }

    @Test
    fun `invalid cleaner targets do not invoke delegate or write intent`() = runTest {
        val outside = temporaryFolder.newFile("outside")
        val delegate = mockk<CacheCleaner>(relaxed = true)
        val recovery = recovery()
        for (target in listOf(outside, data, journal, File(journal, "marker"))) {
            val cleaner = recovery.cleaner("store", listOf(target), delegate)
            assertThat(runCatching { cleaner.clear() }.exceptionOrNull()).isInstanceOf(IOException::class.java)
        }

        coVerify(exactly = 0) { delegate.clear() }
        assertThat(outside.exists()).isTrue()
        assertThat(recovery.hasPendingSessionCleanup()).isFalse()
    }

    @Test
    fun `failed durable intent never invokes delegate`() = runTest {
        val file = file("store")
        journal.parentFile.mkdirs()
        journal.writeText("not a directory")
        val delegate = mockk<CacheCleaner>(relaxed = true)
        val cleaner = recovery().cleaner("store", listOf(file), delegate)

        assertThat(runCatching { cleaner.clear() }.exceptionOrNull()).isInstanceOf(IOException::class.java)

        coVerify(exactly = 0) { delegate.clear() }
        assertThat(file.exists()).isTrue()
    }

    @Test
    fun `cancellation is propagated with marker retained`() = runTest {
        val file = file("store")
        val failure = CancellationException("cancelled")
        val delegate = mockk<CacheCleaner>()
        coEvery { delegate.clear() } throws failure
        val recovery = recovery()

        val result = runCatching { recovery.cleaner("store", listOf(file), delegate).clear() }

        assertThat(result.exceptionOrNull()).isSameInstanceAs(failure)
        assertThat(recovery.hasPendingSessionCleanup()).isTrue()
        recovery().recoverBeforeOpen()
        assertThat(file.exists()).isFalse()
    }

    @Test
    fun `different stores can suspend in delegates concurrently`() = runTest {
        val recovery = recovery()
        val firstStarted = CompletableDeferred<Unit>()
        val secondStarted = CompletableDeferred<Unit>()
        val first = mockk<CacheCleaner>()
        val second = mockk<CacheCleaner>()
        coEvery { first.clear() } coAnswers {
            firstStarted.complete(Unit)
            secondStarted.await()
        }
        coEvery { second.clear() } coAnswers {
            firstStarted.await()
            secondStarted.complete(Unit)
        }

        awaitAll(
            async { recovery.cleaner("first", listOf(file("first")), first).clear() },
            async { recovery.cleaner("second", listOf(file("second")), second).clear() },
        )

        coVerify(exactly = 1) { first.clear() }
        coVerify(exactly = 1) { second.clear() }
        assertThat(recovery.hasPendingSessionCleanup()).isFalse()
    }

    private fun recovery() = StoreRecovery(data, journal)

    private fun file(path: String, contents: String = "stored data"): File = File(data, path).apply {
        parentFile.mkdirs()
        writeText(contents)
    }

    private suspend fun failClear(recovery: StoreRecovery, files: List<File>) {
        val failure = IOException("clear failed")
        val delegate = mockk<CacheCleaner>()
        coEvery { delegate.clear() } throws failure

        val result = runCatching { recovery.cleaner("store", files, delegate).clear() }

        assertThat(result.exceptionOrNull()).isSameInstanceAs(failure)
    }

    private fun writeMarker(paths: List<String>): File {
        journal.mkdirs()
        val id = MessageDigest.getInstance("SHA-256").digest("store".toByteArray())
            .joinToString("") { "%02x".format(it) }
        return File(journal, "$id.pending").apply {
            DataOutputStream(outputStream()).use { output ->
                output.writeUTF("store-recovery-v1")
                output.writeUTF(id)
                output.writeInt(paths.size)
                paths.forEach(output::writeUTF)
            }
        }
    }
}
