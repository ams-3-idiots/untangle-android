package com.untangle.core.cache

import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.nio.file.DirectoryIteratorException
import java.nio.file.Files
import java.nio.file.InvalidPathException
import java.nio.file.LinkOption.NOFOLLOW_LINKS
import java.nio.file.NoSuchFileException
import java.nio.file.Path
import java.nio.file.StandardCopyOption.ATOMIC_MOVE
import java.nio.file.StandardCopyOption.REPLACE_EXISTING
import java.nio.file.attribute.BasicFileAttributes
import java.security.MessageDigest

class StoreRecovery(
    private val dataDirectory: File,
    private val journalDirectory: File,
) {
    private val lock = Any()
    private var recovered = false
    private val resetFailures = mutableMapOf<Path, IOException>()
    private var journalFailure: IOException? = null

    fun recoverBeforeOpen(): Unit = synchronized(lock) {
        if (recovered) return
        recovered = true
        val markers = try {
            markers()
        } catch (failure: IOException) {
            journalFailure = failure
            return
        }
        for (marker in markers.filter { it.fileName.toString() != SESSION_MARKER }) {
            val files = try {
                readIntent(marker)
            } catch (failure: IOException) {
                journalFailure = failure
                continue
            }
            try {
                files.forEach { Files.deleteIfExists(it) }
                Files.deleteIfExists(marker)
            } catch (failure: IOException) {
                files.forEach { resetFailures[it] = failure }
            }
        }
    }

    fun throwIfResetFailed(file: File): Unit = synchronized(lock) {
        journalFailure?.let { throw StoreResetException(it) }
        if (resetFailures.isEmpty()) return
        resetFailures[file.canonicalFile.toPath()]?.let { throw StoreResetException(it) }
    }

    fun beginSessionCleanup(): Unit = synchronized(lock) {
        writeAtomically(SESSION_MARKER) { writeUTF(SESSION_MARKER) }
    }

    fun hasPendingSessionCleanup(): Boolean = synchronized(lock) {
        if (journalFailure != null || resetFailures.isNotEmpty()) return true
        try {
            markers().isNotEmpty()
        } catch (_: IOException) {
            true
        }
    }

    fun completeSessionCleanup(): Unit = synchronized(lock) {
        journalFailure?.let { throw it }
        resetFailures.values.firstOrNull()?.let { throw it }
        if (markers().any { it.fileName.toString() != SESSION_MARKER }) {
            throw IOException("Store cleanup is still pending")
        }
        Files.deleteIfExists(journalDirectory.toPath().resolve(SESSION_MARKER))
        Unit
    }

    fun cleaner(id: String, files: List<File>, delegate: CacheCleaner): CacheCleaner {
        require(id.isNotEmpty())
        val storeId = MessageDigest.getInstance("SHA-256").digest(id.toByteArray(Charsets.UTF_8))
            .joinToString("") { "%02x".format(it) }
        val markerName = "$storeId.pending"
        val storeFiles = files.toList()
        return CacheCleaner {
            synchronized(lock) {
                storeFiles.forEach { throwIfResetFailed(it) }
                val paths = storeFiles.map { relativePath(it) }
                if (paths.isEmpty() || paths.size > MAX_FILES) throw IOException("Invalid store file count")
                writeAtomically(markerName) {
                    writeUTF(STORE_FORMAT)
                    writeUTF(storeId)
                    writeInt(paths.size)
                    paths.forEach { writeUTF(it) }
                }
            }
            delegate.clear()
            synchronized(lock) {
                Files.deleteIfExists(journalDirectory.toPath().resolve(markerName))
            }
        }
    }

    private fun markers(): List<Path> {
        val directory = journalDirectory.toPath()
        val attributes = try {
            Files.readAttributes(directory, BasicFileAttributes::class.java, NOFOLLOW_LINKS)
        } catch (_: NoSuchFileException) {
            return emptyList()
        }
        if (!attributes.isDirectory) throw IOException("Recovery journal is not a directory")
        try {
            return Files.newDirectoryStream(directory).use { entries ->
                entries.filterNot { TEMPORARY_MARKER.matches(it.fileName.toString()) }
            }
        } catch (failure: DirectoryIteratorException) {
            throw IOException("Cannot read recovery journal", failure)
        }
    }

    private fun readIntent(marker: Path): List<Path> {
        if (!Files.isRegularFile(marker, NOFOLLOW_LINKS)) throw IOException("Invalid store marker")
        return DataInputStream(Files.newInputStream(marker)).use { input ->
            if (input.readUTF() != STORE_FORMAT) throw IOException("Invalid store marker format")
            val storeId = input.readUTF()
            if (!STORE_ID.matches(storeId) || marker.fileName.toString() != "$storeId.pending") {
                throw IOException("Store marker identity mismatch")
            }
            val count = input.readInt()
            if (count !in 1..MAX_FILES) throw IOException("Invalid store file count")
            val files = List(count) {
                val relative = input.readUTF()
                val path = try {
                    File(relative).toPath()
                } catch (failure: InvalidPathException) {
                    throw IOException("Invalid store path", failure)
                }
                if (relative.isEmpty() || relative.length > MAX_PATH_LENGTH || path.isAbsolute ||
                    path.any { it.toString() == ".." || it.toString() == "." }
                ) {
                    throw IOException("Invalid relative store path")
                }
                confinedFile(File(dataDirectory, relative))
            }
            if (input.read() != -1) throw IOException("Trailing store marker content")
            files
        }
    }

    private fun relativePath(file: File): String {
        val path = dataDirectory.canonicalFile.toPath().relativize(confinedFile(file)).toString()
        if (path.length > MAX_PATH_LENGTH) throw IOException("Store path is too long")
        return path
    }

    private fun confinedFile(file: File): Path {
        val root = dataDirectory.canonicalFile.toPath()
        val journal = journalDirectory.canonicalFile.toPath()
        val path = file.canonicalFile.toPath()
        if (path == root || !path.startsWith(root) || path.startsWith(journal) || journal.startsWith(path)) {
            throw IOException("Store path is outside the allowed data directory")
        }
        return path
    }

    private fun writeAtomically(name: String, write: DataOutputStream.() -> Unit) {
        val directory = journalDirectory.toPath()
        Files.createDirectories(directory)
        if (!Files.isDirectory(directory, NOFOLLOW_LINKS)) throw IOException("Invalid recovery journal")
        val temporary = Files.createTempFile(directory, "$name.", ".tmp")
        try {
            FileOutputStream(temporary.toFile()).use { stream ->
                val output = DataOutputStream(stream)
                output.write()
                output.flush()
                stream.fd.sync()
            }
            Files.move(temporary, directory.resolve(name), ATOMIC_MOVE, REPLACE_EXISTING)
        } finally {
            try {
                Files.deleteIfExists(temporary)
            } catch (_: IOException) {
                // 커밋 전 임시 파일은 삭제 의도가 아니며 복구 대상에서 제외한다.
            }
        }
    }

    private companion object {
        const val SESSION_MARKER = "session.pending"
        const val STORE_FORMAT = "store-recovery-v1"
        const val MAX_FILES = 64
        const val MAX_PATH_LENGTH = 4096
        val STORE_ID = Regex("[0-9a-f]{64}")
        val TEMPORARY_MARKER = Regex("(?:session|[0-9a-f]{64})\\.pending\\.[0-9]+\\.tmp")
    }
}
