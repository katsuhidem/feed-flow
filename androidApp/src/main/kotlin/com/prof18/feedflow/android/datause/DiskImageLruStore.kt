package com.prof18.feedflow.android.datause

import java.io.File
import java.security.MessageDigest

/**
 * fork (Phase 4n): simple on-disk LRU image cache keyed by SHA-256 of the image URL.
 * Stores each entry as `<hash>.bin` (bytes) + `<hash>.meta` (MIME type) with atomic rename.
 */
internal class DiskImageLruStore(
    private val dir: File,
    private val maxBytes: Long = DEFAULT_MAX_BYTES,
    private val trimTargetBytes: Long = (maxBytes * TRIM_TARGET_RATIO).toLong(),
) {
    data class Entry(
        val file: File,
        val mimeType: String,
    )

    private val writeLock = Any()

    fun lookup(url: String): Entry? {
        val key = keyOf(url)
        val bin = File(dir, "$key$BIN_EXT")
        if (!bin.exists() || bin.length() <= 0L) return null
        val now = System.currentTimeMillis()
        if (now - bin.lastModified() > TOUCH_INTERVAL_MS) {
            bin.setLastModified(now)
        }
        val meta = File(dir, "$key$META_EXT")
        val mime = runCatching { if (meta.exists()) meta.readText().trim() else "" }
            .getOrDefault("")
            .ifBlank { guessMimeFromUrl(url) }
        return Entry(file = bin, mimeType = mime)
    }

    fun contains(url: String): Boolean {
        val bin = File(dir, "${keyOf(url)}$BIN_EXT")
        return bin.exists() && bin.length() > 0L
    }

    fun put(url: String, bytes: ByteArray, mimeType: String): Entry? {
        if (bytes.isEmpty()) return null
        synchronized(writeLock) {
            if (!dir.exists()) dir.mkdirs()
            val key = keyOf(url)
            val bin = File(dir, "$key$BIN_EXT")
            val meta = File(dir, "$key$META_EXT")
            val tmp = File(dir, "$key.tmp")
            return try {
                tmp.writeBytes(bytes)
                if (bin.exists()) bin.delete()
                if (!tmp.renameTo(bin)) {
                    bin.writeBytes(bytes)
                    tmp.delete()
                }
                val cleanMime = mimeType.substringBefore(';').trim().ifBlank { guessMimeFromUrl(url) }
                meta.writeText(cleanMime)
                evictIfNeededLocked()
                Entry(file = bin, mimeType = cleanMime)
            } catch (_: Exception) {
                tmp.delete()
                null
            }
        }
    }

    fun totalBytes(): Long {
        if (!dir.exists()) return 0L
        return dir.listFiles()?.filter { it.isFile && it.name.endsWith(BIN_EXT) }?.sumOf { it.length() } ?: 0L
    }

    fun delete(url: String): Boolean = deleteAll(listOf(url)) > 0

    fun deleteAll(urls: Collection<String>): Int {
        if (urls.isEmpty()) return 0
        synchronized(writeLock) {
            if (!dir.exists()) return 0
            var deleted = 0
            for (url in urls) {
                val key = keyOf(url)
                val bin = File(dir, "$key$BIN_EXT")
                val meta = File(dir, "$key$META_EXT")
                if (bin.exists() && bin.delete()) {
                    deleted++
                }
                if (meta.exists()) {
                    meta.delete()
                }
            }
            return deleted
        }
    }

    fun clearAll() {
        synchronized(writeLock) {
            if (!dir.exists()) return
            dir.listFiles()?.forEach { it.delete() }
        }
    }

    private fun evictIfNeededLocked() {
        val binFiles = dir.listFiles { file -> file.isFile && file.name.endsWith(BIN_EXT) } ?: return
        var total = binFiles.sumOf { it.length() }
        if (total <= maxBytes) return
        val sortedOldestFirst = binFiles.sortedBy { it.lastModified() }
        for (file in sortedOldestFirst) {
            if (total <= trimTargetBytes) break
            val size = file.length()
            val meta = File(dir, file.name.removeSuffix(BIN_EXT) + META_EXT)
            if (file.delete()) {
                total -= size
            }
            meta.delete()
        }
    }

    private fun keyOf(url: String): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(url.toByteArray(Charsets.UTF_8))
        val sb = StringBuilder(digest.size * 2)
        for (b in digest) {
            val i = b.toInt() and 0xff
            sb.append(HEX[i ushr 4])
            sb.append(HEX[i and 0x0f])
        }
        return sb.toString()
    }

    companion object {
        const val DEFAULT_MAX_BYTES = 300L * 1024L * 1024L // 300 MB
        private const val TRIM_TARGET_RATIO = 0.85
        private const val TOUCH_INTERVAL_MS = 60L * 60L * 1000L
        private const val BIN_EXT = ".bin"
        private const val META_EXT = ".meta"
        private const val HEX = "0123456789abcdef"

        fun guessMimeFromUrl(url: String): String {
            val path = url.substringBefore('?').substringBefore('#').lowercase()
            return when {
                path.endsWith(".png") -> "image/png"
                path.endsWith(".webp") -> "image/webp"
                path.endsWith(".gif") -> "image/gif"
                path.endsWith(".svg") -> "image/svg+xml"
                path.endsWith(".avif") -> "image/avif"
                path.endsWith(".ico") -> "image/x-icon"
                else -> "image/jpeg"
            }
        }
    }
}
