package com.example.khitomiviewer.repository.online

import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.io.File
import java.io.IOException
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.security.MessageDigest

/** Only validated CDN responses belong here. The OS may evict the entire directory. */
internal class OnlineCache(
    private val directory: File,
    private val memoryLimit: Int = 4 * 1024 * 1024,
    private val diskLimit: Long = 16L * 1024 * 1024,
    private val now: () -> Long = System::currentTimeMillis
) {
    // Large block lists must not evict gallery details or share their striped locks.
    internal fun blockedIndexCache() = OnlineCache(directory.resolve("blocked-v1"), 512 * 1024, 2L * 1024 * 1024, now)

    private class Entry(val bytes: ByteArray, val savedAt: Long)
    private val memory = LinkedHashMap<String, Entry>(32, 0.75f, true)
    private var memorySize = 0
    private val locks = Array(256) { Mutex() }
    private val diskLock = Mutex()
    // Load the eviction order once on the IO dispatcher, then update it under diskLock.
    private val diskEntries by lazy {
        val files = directory.listFiles { f -> f.extension == "bin" }.orEmpty()
        files.sortedBy { it.lastModified() }.associateWithTo(linkedMapOf()) { it.length() }
    }

    suspend fun <T> get(
        path: String,
        ttlMillis: Long,
        refresh: Boolean,
        decode: (ByteArray) -> T,
        download: suspend () -> ByteArray
    ): T = locks[path.hashCode() and 255].withLock {
        if (!refresh) {
            val entry = synchronized(memory) { memory[path] } ?: read(path)
            if (entry != null && now() - entry.savedAt in 0 until ttlMillis) {
                try {
                    val value = decode(entry.bytes)
                    remember(path, entry)
                    return@withLock value
                } catch (_: InvalidResponse) {
                    // A damaged disk entry is a miss. Try the server once.
                }
            }
        }

        val bytes = download()
        val value = decode(bytes)
        currentCoroutineContext().ensureActive()
        val entry = Entry(bytes, now())
        remember(path, entry)
        diskLock.withLock { write(path, entry) }
        value
    }

    private fun remember(path: String, entry: Entry) = synchronized(memory) {
        memorySize -= memory.remove(path)?.bytes?.size ?: 0
        if (entry.bytes.size <= memoryLimit) {
            memory[path] = entry
            memorySize += entry.bytes.size
            val iterator = memory.values.iterator()
            while (memorySize > memoryLimit) {
                memorySize -= iterator.next().bytes.size
                iterator.remove()
            }
        }
    }

    private fun file(path: String): File {
        val digest = MessageDigest.getInstance("SHA-256").digest(path.toByteArray())
        return File(directory, java.util.Base64.getUrlEncoder().withoutPadding().encodeToString(digest) + ".bin")
    }

    private fun read(path: String): Entry? = try {
        val source = file(path)
        val timestamp = source.lastModified()
        if (source.length() in 1..diskLimit) Entry(source.readBytes(), timestamp) else null
    } catch (_: IOException) {
        null
    }

    private fun write(path: String, entry: Entry) {
        val target = file(path)
        try {
            directory.mkdirs()
            if (entry.bytes.size > diskLimit) {
                target.delete()
                return
            }
            val temp = File(directory, "pending.tmp")
            temp.writeBytes(entry.bytes)
            Files.move(temp.toPath(), target.toPath(), StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING)
            target.setLastModified(entry.savedAt)
            diskEntries.remove(target)
            diskEntries[target] = entry.bytes.size.toLong()
            var total = diskEntries.values.sum()
            val iterator = diskEntries.iterator()
            while ((total > diskLimit || diskEntries.size > 256) && iterator.hasNext()) {
                val (old, size) = iterator.next()
                if (old.delete() || !old.exists()) {
                    total -= size
                    iterator.remove()
                }
            }
        } catch (_: IOException) {
            // Cache pressure must not prevent returning a successful network result.
        }
    }
}
