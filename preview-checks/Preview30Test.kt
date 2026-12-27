package com.nuvio.tv

import com.nuvio.tv.live.*
import com.nuvio.tv.livetv.player.*
import com.nuvio.tv.livetv.ui.*
import java.io.File
import java.io.IOException
import java.nio.file.Files
import org.junit.Assert.*
import org.junit.Test

class Preview30Test {
    private val mib = 1024L * 1024
    private val page = 188 * 256
    private fun signal() = File(checkNotNull(System.getProperty("eclipse.ts"))).readBytes()

    @Test fun ratesAndBounds() {
        assertEquals(10_000, scanDistance(0, SKIP_MS))
        assertEquals(-30_000, scanDistance(2, -SKIP_MS))
        assertEquals(120_000, scanDistance(1, MINUTE_MS))
        assertEquals(70_000, scanDistance(6, SKIP_MS))
        assertEquals(100_000, scanDistance(7, SKIP_MS))
        assertTrue(scanDistance(50, SKIP_MS) > 3_600_000L)
        assertEquals("1:05", replayTime(-65_000))
        assertEquals("1:00:05", replayTime(3_605_000))
        val window = ReplayRange(11_000, 80_000, 97_000)
        assertEquals(11_000, window.target(scanDistance(25, -SKIP_MS)))
        assertEquals(97_000, window.target(scanDistance(20, SKIP_MS)))
        assertEquals(70_000, window.target(-SKIP_MS))
    }

    @Test fun constrainedStorage() {
        assertEquals(0L, replayBudget(0))
        assertEquals(0L, replayBudget(575 * mib))
        assertEquals(384 * mib, replayBudget(1024 * mib))
        assertEquals(8 * 1024 * mib, replayBudget(512 * 1024 * mib))
        assertNull(ReplayFile.create(File("unused"), 0))
    }

    private fun verifyCopy(file: ReplayFile, bytes: ByteArray, start: Int, size: Int) {
        val buffer = ByteArray(size)
        var pos = 0
        while (pos < size) {
            val read = file.read(start.toLong() + pos, buffer, pos, size - pos)
            check(read > 0)
            pos += read
        }
        assertArrayEquals(bytes.copyOfRange(start, start + size), buffer)
    }

    @Test fun privateFileWithSparseTimeIndex() {
        val bytes = signal()
        val dir = Files.createTempDirectory("eclipse-session").toFile()
        val file = checkNotNull(ReplayFile.create(dir, 16 * mib))
        try {
            assertTrue(dir.listFiles()!!.isEmpty())
            // Vary the sizes to split packets across network reads.
            for (start in bytes.indices step 13517) {
                val chunk = bytes.copyOfRange(start, minOf(start + 13517, bytes.size))
                file.append(chunk, chunk.size)
            }
            file.finish(null)
            val window = checkNotNull(file.windowUs())
            assertEquals(0L, window.first)
            assertTrue(window.last in 92_000_000L..97_000_000L)
            val at = file.index.offset(68_000_000).toInt()
            assertTrue(at in 1 until bytes.size && bytes[at] == 0x47.toByte())
            verifyCopy(file, bytes, at, 65536)
            verifyCopy(file, bytes, 0, 100000)
            verifyCopy(file, bytes, bytes.size - 13000, 13000)
            assertEquals(-1, file.read(bytes.size.toLong(), ByteArray(1), 0, 1))
        } finally {
            file.close()
            assertEquals(-1, file.read(0, ByteArray(1), 0, 1))
            assertTrue(dir.delete())
        }
    }

    @Test fun oldestPagesRollWithoutCorruptingTheRest() {
        val bytes = signal()
        val dir = Files.createTempDirectory("eclipse-ring").toFile()
        val capacity = page * 30
        val file = checkNotNull(ReplayFile.create(dir, capacity.toLong()))
        try {
            file.append(bytes, bytes.size)
            file.finish(null)
            val window = checkNotNull(file.windowUs())
            assertTrue(window.first > 0L && window.last > 90_000_000L)
            assertTrue(runCatching { file.read(0, ByteArray(1), 0, 1) }.exceptionOrNull() is IOException)
            val oldest = bytes.size / page * page - capacity
            assertTrue(file.index.offset(0) >= oldest)
            verifyCopy(file, bytes, oldest, 5000)
            verifyCopy(file, bytes, capacity - 2500, 9000)
            verifyCopy(file, bytes, bytes.size - 65536, 65536)
        } finally {
            file.close()
            assertTrue(dir.delete())
        }
    }

    @Test fun searchAndBackupLogosStayEquivalent() {
        val main = Stream("Local station", "Live", "42", "id", "a", "one")
        val streams = listOf("a", "b", "b", null, "c", "d", "e").mapIndexed { i, art ->
            main.copy(logo = art, url = "station-$i")
        }
        val ch = Channel("key", main, setOf("Live"), streams, null)
        val group = Group("all", "All", listOf(ch))
        val prefs = Choices(channelNumbers = mapOf("key" to 42))
        fun result(term: String) = searchRows(group, prefs, term, 0) {}
        val card = ch.toLive(0, prefs)
        assertEquals(listOf("b","c","d"), card.logoBackups)
        assertEquals(streams.drop(1).map { it.url to it.headers }, card.alternates)
        assertEquals(listOf(card), result("local"))
        assertEquals(listOf(card), result(card.number.toString()))
        assertTrue(result("0" + card.number).isEmpty())
        assertTrue(result("+42").isEmpty())
    }
}
