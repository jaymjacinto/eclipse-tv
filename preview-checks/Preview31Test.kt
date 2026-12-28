package com.nuvio.tv

import com.nuvio.tv.livetv.player.*
import java.io.File
import java.nio.file.Files
import kotlin.concurrent.thread
import org.junit.Assert.*
import org.junit.Test

internal const val WRAP = 1L shl 33

/** Offsets of the PTS in every packet that starts a timed audio or video frame. */
internal fun ptsOffsets(ts: ByteArray): List<Int> = (0..ts.size - 188 step 188).mapNotNull { at ->
    fun u(j: Int) = ts[j].toInt() and 255
    if (u(at+1) and 0x40 == 0 || u(at+3) and 0x10 == 0) return@mapNotNull null
    val p = at + 4 + if (u(at+3) and 32 != 0) u(at+4) + 1 else 0
    if (p + 14 <= at + 188 && u(p) == 0 && u(p+1) == 0 && u(p+2) == 1 && u(p+3) in 0xc0..0xef && u(p+7) >= 128) p + 9 else null
}

internal fun readPts(ts: ByteArray, p: Int): Long {
    fun u(j: Int) = ts[p+j].toLong() and 255
    return ((u(0) shr 1 and 7) shl 30) + (u(1) shl 22) + ((u(2) shr 1) shl 15) + (u(3) shl 7) + (u(4) shr 1)
}

/** Move the PTS and DTS of a copy of the signal, wrapping at 33 bits. */
internal fun shiftClock(source: ByteArray, ticks: Long): ByteArray {
    val ts = source.copyOf()
    for (p in ptsOffsets(source)) for (q in if (ts[p-2].toInt() and 64 != 0) listOf(p, p+5) else listOf(p)) {
        val t = Math.floorMod(readPts(ts, q) + ticks, WRAP)
        ts[q] = (ts[q].toInt() and 0xf1 or (((t shr 30).toInt() and 7) shl 1)).toByte()
        ts[q+1] = (t shr 22).toByte()
        ts[q+2] = (((t shr 15).toInt() and 127) * 2 + 1).toByte()
        ts[q+3] = (t shr 7).toByte()
        ts[q+4] = ((t.toInt() and 127) * 2 + 1).toByte()
    }
    return ts
}

class Preview31Test {
    private val page = 188 * 256
    private fun signal() = File(checkNotNull(System.getProperty("eclipse.ts"))).readBytes()

    private fun saved(bytes: ByteArray, limit: Long = 32L shl 20): Pair<LongRange, ByteArray> {
        val dir = Files.createTempDirectory("eclipse-clock").toFile()
        val file = checkNotNull(ReplayFile.create(dir, limit))
        try {
            for (start in bytes.indices step 13517) {
                val chunk = bytes.copyOfRange(start, minOf(start + 13517, bytes.size))
                file.append(chunk, chunk.size)
            }
            file.finish(null)
            val out = ByteArray(bytes.size)
            var pos = 0
            while (pos < out.size) pos += file.read(pos.toLong(), out, pos, out.size - pos).also { check(it > 0) }
            return checkNotNull(file.windowUs()) to out
        } finally {
            file.close()
            dir.delete()
        }
    }

    @Test fun steadyChannelIsStoredUnchanged() {
        // Include a normal 33-bit wrap half way through.
        val bytes = shiftClock(signal(), WRAP - 48 * 90_000L)
        val (window, out) = saved(bytes)
        assertArrayEquals(bytes, out)
        assertTrue(window.first == 0L && window.last in 92_000_000L..97_000_000L)
    }

    @Test fun clockJumpsKeepOneTimelineAndAudioSync() {
        val part = signal()
        // Restart, small and large forward jumps, a backward jump and one across the wrap.
        for (seconds in listOf(0L, 96L + 7, 96L + 60, 96L + 3600, -1800L, 90_000L)) {
            val bytes = part + shiftClock(part, seconds * 90_000L)
            val (window, out) = saved(bytes)
            assertEquals(0L, window.first)
            assertTrue("$seconds: $window", window.last in 185_000_000L..196_000_000L)
            val at = ptsOffsets(bytes)
            assertEquals(at, ptsOffsets(out))
            val moved = at.map { Math.floorMod(readPts(out, it) - readPts(bytes, it), WRAP) }
            // Audio and video move together, otherwise lip sync would drift.
            assertEquals(1, moved.filterIndexed { i, _ -> at[i] >= part.size }.distinct().size)
            assertTrue(moved.filterIndexed { i, _ -> at[i] < part.size }.all { it == 0L })
        }
    }

    @Test fun interleavedAudioFromTheOldClockStaysInPlace() {
        val part = signal()
        val next = shiftClock(part, 3600 * 90_000L)
        // Hold two seconds of the old audio back until after the new video has started.
        val packets = part.toList().chunked(188).map { it.toByteArray() }
        fun pid(b: ByteArray) = ((b[1].toInt() and 31) shl 8) or (b[2].toInt() and 255)
        val audio = 0x101
        val cut = packets.size * 94 / 96
        val late = packets.drop(cut).filter { pid(it) == audio }
        val head = packets.take(cut) + packets.drop(cut).filter { pid(it) != audio }
        val lead = next.copyOfRange(0, 188 * 40)
        val bytes = (head + lead.toList().chunked(188).map { it.toByteArray() } + late).fold(java.io.ByteArrayOutputStream()) { o, b -> o.apply { write(b) } }.toByteArray() +
            next.copyOfRange(lead.size, next.size)
        val (window, out) = saved(bytes)
        assertTrue("$window", window.last in 185_000_000L..196_000_000L)
        val from = head.size * 188
        val at = ptsOffsets(bytes)
        val old = at.filter { it in from + lead.size until from + lead.size + late.size * 188 }
        assertTrue(old.isNotEmpty())
        for (p in old) assertEquals(readPts(bytes, p), readPts(out, p))
        assertEquals(1, at.filter { it >= from && it !in old }.map { Math.floorMod(readPts(out, it) - readPts(bytes, it), WRAP) }.distinct().size)
    }

    @Test fun aFullFileWaitsForAPausedViewer() {
        val bytes = signal()
        val dir = Files.createTempDirectory("eclipse-pause").toFile()
        val file = checkNotNull(ReplayFile.create(dir, page * 14L))
        // The viewer starts reading with the first packets, before an unpaced feed can lap the small file.
        val first = 188 * 100
        file.append(bytes, first)
        val out = ByteArray(bytes.size)
        var pos = file.read(0, out, 0, 4096)
        val rest = bytes.copyOfRange(first, bytes.size)
        val feed = thread { file.append(rest, rest.size); file.finish(null) }
        try {
            // Paused. The feed must fill the file, then stop short of the next bytes to load.
            Thread.sleep(700)
            assertTrue(feed.isAlive)
            assertFalse(file.stale)
            while (pos < out.size) pos += file.read(pos.toLong(), out, pos, minOf(4096, out.size - pos)).also { check(it > 0) }
            assertArrayEquals(bytes, out)
            feed.join(5000)
            assertFalse(feed.isAlive)
        } finally {
            file.close()
            dir.delete()
        }
    }

    @Test fun changingChannelReleasesAWaitingFeed() {
        val bytes = signal()
        val dir = Files.createTempDirectory("eclipse-release").toFile()
        val file = checkNotNull(ReplayFile.create(dir, page * 14L))
        file.append(bytes, 188 * 100)
        file.read(0, ByteArray(100), 0, 100)
        val rest = bytes.copyOfRange(188 * 100, bytes.size)
        val feed = thread { file.append(rest, rest.size) }
        Thread.sleep(300)
        assertTrue(feed.isAlive)
        file.close()
        feed.join(3000)
        assertFalse(feed.isAlive)
        assertEquals(-1, file.read(0, ByteArray(1), 0, 1))
        dir.delete()
    }
}
