package com.prof18.feedflow.android.datause

import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test
import java.io.File
import java.nio.file.Files

class DiskImageLruStoreTest {
    private lateinit var tempDir: File

    @Before
    fun setUp() {
        tempDir = Files.createTempDirectory("disk-image-lru-test").toFile()
    }

    @After
    fun tearDown() {
        tempDir.deleteRecursively()
    }

    @Test
    fun `put and lookup preserves bytes and normalized mime type`() {
        val store = DiskImageLruStore(tempDir, maxBytes = 10_000)
        val payload = byteArrayOf(1, 2, 3, 4, 5)

        store.put("https://example.com/a.webp", payload, "image/webp; charset=binary")
        val entry = store.lookup("https://example.com/a.webp")

        assertNotNull(entry)
        assertEquals("image/webp", entry!!.mimeType)
        assertArrayEquals(payload, entry.file.readBytes())
        assertEquals(5L, store.totalBytes())
    }

    @Test
    fun `evicts oldest entries when exceeding maxBytes`() {
        val store = DiskImageLruStore(tempDir, maxBytes = 100, trimTargetBytes = 70)

        val first = store.put("https://example.com/1.jpg", ByteArray(40) { 1 }, "image/jpeg")!!
        first.file.setLastModified(1_000L)

        val second = store.put("https://example.com/2.jpg", ByteArray(40) { 2 }, "image/jpeg")!!
        second.file.setLastModified(2_000L)

        // Adding 40 bytes pushes total to 120 (> 100), evicting oldest (1.jpg, and 2.jpg to get <= 70).
        val third = store.put("https://example.com/3.jpg", ByteArray(40) { 3 }, "image/jpeg")!!
        third.file.setLastModified(3_000L)

        assertNull(store.lookup("https://example.com/1.jpg"))
        assertNotNull(store.lookup("https://example.com/3.jpg"))
        assertEquals(40L, store.totalBytes())
    }

    @Test
    fun `deleteAll removes targeted entries without affecting other cached images`() {
        val store = DiskImageLruStore(tempDir, maxBytes = 10_000)
        store.put("https://example.com/a.jpg", ByteArray(20) { 1 }, "image/jpeg")
        store.put("https://example.com/b.png", ByteArray(30) { 2 }, "image/png")
        store.put("https://example.com/c.webp", ByteArray(40) { 3 }, "image/webp")

        val removed = store.deleteAll(
            listOf("https://example.com/a.jpg", "https://example.com/missing.jpg", "https://example.com/c.webp"),
        )

        assertEquals(2, removed)
        assertNull(store.lookup("https://example.com/a.jpg"))
        assertNotNull(store.lookup("https://example.com/b.png"))
        assertNull(store.lookup("https://example.com/c.webp"))
        assertEquals(30L, store.totalBytes())
    }

    @Test
    fun `clearAll removes all files`() {
        val store = DiskImageLruStore(tempDir, maxBytes = 10_000)
        store.put("https://example.com/x.png", ByteArray(16) { 9 }, "image/png")
        assertEquals(16L, store.totalBytes())

        store.clearAll()

        assertNull(store.lookup("https://example.com/x.png"))
        assertEquals(0L, store.totalBytes())
    }
}
