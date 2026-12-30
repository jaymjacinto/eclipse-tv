package com.nuvio.tv

import android.app.Application
import android.net.Uri
import androidx.media3.common.C
import androidx.media3.datasource.ByteArrayDataSource
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DataSpec
import com.nuvio.tv.livetv.player.*
import java.io.File
import java.io.IOException
import java.nio.file.Files
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlin.concurrent.thread
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class LiveFeed32Test {
    private val page = 188 * 256
    private fun signal() = File(checkNotNull(System.getProperty("eclipse.ts"))).readBytes()
    private fun pid(b: ByteArray, at: Int) = ((b[at + 1].toInt() and 31) shl 8) or (b[at + 2].toInt() and 255)

    /** Presentation times per track, in the order they arrive. */
    private fun times(b: ByteArray) = (b.indices step 188).filter {
        b[it + 1].toInt() and 0x40 != 0 && b[it + 3].toInt() and 16 != 0
    }.mapNotNull { at ->
        val p = at + 4 + if (b[at + 3].toInt() and 32 != 0) (b[at + 4].toInt() and 255) + 1 else 0
        if (p + 14 <= at + 188 && b[p].toInt() == 0 && b[p + 1].toInt() == 0 && b[p + 2].toInt() == 1 &&
            (b[p + 3].toInt() and 255) in 0xc0..0xef) pid(b, at) to readPts(b, p + 9) else null
    }.groupBy({ it.first }, { it.second })

    private fun joined(vararg parts: ByteArray): ByteArray {
        val file = ReplayFile.memoryOnly(false)
        try {
            parts.forEachIndexed { i, part ->
                if (i > 0) file.rejoin()
                for (start in part.indices step 13517) {
                    val chunk = part.copyOfRange(start, minOf(start + 13517, part.size))
                    file.append(chunk, chunk.size)
                }
            }
            file.finish(null)
            val out = java.io.ByteArrayOutputStream()
            val block = ByteArray(65536)
            while (true) { val n = file.read(out.size().toLong(), block, 0, block.size); if (n < 0) break; out.write(block, 0, n) }
            return out.toByteArray()
        } finally { file.close() }
    }

    private fun cut(b: ByteArray, seconds: Double) = (b.size * seconds / 96).toInt()

    @Test fun aNewConnectionContinuesAtTheSamePicture() {
        val all = signal()
        val whole = times(all)
        // The old connection breaks in the middle of a packet. The new one repeats the last 12 seconds.
        val out = joined(all.copyOf(cut(all, 40.0) + 77), all.copyOfRange(cut(all, 28.0) / 188 * 188, all.size))
        assertEquals(0, out.size % 188)
        val got = times(out)
        assertEquals(whole.keys, got.keys)
        for ((track, list) in whole) {
            // The unfinished picture is sent again. Nothing is missing.
            assertEquals(list, got.getValue(track).distinct())
            assertTrue(got.getValue(track).size - list.size <= 1)
        }
    }

    @Test fun aGapKeepsBothTracksInOrder() {
        val all = signal()
        val out = times(joined(all.copyOf(cut(all, 40.0)), all.copyOfRange(cut(all, 43.0) / 188 * 188, all.size)))
        for (list in out.values) {
            assertEquals(list.sorted(), list.sorted().also { assertTrue(list.zipWithNext().all { (a, b) -> b >= a - 90_000 }) })
            assertTrue(list.last() - list.first() in 90L * 90_000..97L * 90_000)
        }
        assertEquals(2, out.size)
    }

    @Test fun anotherClockContinuesWithoutAJump() {
        val all = signal()
        for (shift in listOf(-30L, -2L, 3L, 4000L)) {
            // Other pictures, so nothing in the new connection matches the old one.
            val next = shiftClock(all.copyOfRange(cut(all, 50.0) / 188 * 188, all.size), Math.floorMod((shift - 50 + 40) * 90_000L, WRAP))
            val out = times(joined(all.copyOf(cut(all, 40.0)), next))
            for (list in out.values) {
                val steps = list.zipWithNext { a, b -> b - a }
                assertTrue("$shift: ${steps.min()}..${steps.max()}", steps.min() > -90_000 && steps.max() < 5 * 90_000)
            }
        }
    }

    /** What each picture shows, without its time. */
    private fun pictures(b: ByteArray) = (b.indices step 188).filter { b[it + 1].toInt() and 0x40 != 0 && pid(b, it) == 0x100 }.map { at ->
        val p = at + 4 + if (b[at + 3].toInt() and 32 != 0) (b[at + 4].toInt() and 255) + 1 else 0
        b.copyOfRange(p + 9 + (b[p + 8].toInt() and 255), at + 188).toList()
    }

    private fun onlyOnce(name: String, all: ByteArray, out: ByteArray) {
        val want = pictures(all)
        val got = pictures(out).let { list -> list.filterIndexed { i, x -> i == 0 || x != list[i - 1] } }
        assertEquals("$name: pictures", want.size, got.size)
        assertEquals(name, want, got)
        for ((track, list) in times(out)) {
            val steps = list.zipWithNext { a, b -> b - a }
            assertTrue("$name $track: ${steps.min()}..${steps.max()}", steps.min() > -60_000 && steps.max() < 90_000)
        }
    }

    // Jay, 2026-12-29: a channel plays for a while and then jumps back about 8 seconds.
    @Test fun repeatedVideoWithAnotherClockIsSkipped() {
        val all = signal()
        for (shift in listOf(-32L, -5L, -2L, 0L, 3L, 4000L)) for (back in listOf(2.0, 8.0, 15.0)) {
            val next = all.copyOfRange(cut(all, 40.0 - back) / 188 * 188, all.size)
            onlyOnce("new connection $shift $back", all, joined(all.copyOf(cut(all, 40.0)), shiftClock(next, Math.floorMod(shift * 90_000L, WRAP))))
        }
    }

    @Test fun videoRepeatedOnTheSameConnectionIsSkipped() {
        val all = signal()
        for (shift in listOf(0L, -32L)) for (back in listOf(3.0, 8.0, 15.0)) {
            val next = all.copyOfRange(cut(all, 40.0 - back) / 188 * 188, all.size)
            onlyOnce("same connection $shift $back", all,
                joined(all.copyOf(cut(all, 40.0) / 188 * 188) + shiftClock(next, Math.floorMod(shift * 90_000L, WRAP))))
        }
    }

    @Test fun slowStorageNeverHoldsUpThePicture() {
        val all = signal()
        val dir = Files.createTempDirectory("eclipse-slow").toFile()
        val stuck = CountDownLatch(1)
        // Memory for 14 pages, and storage that never finishes its first page.
        val file = checkNotNull(ReplayFile.create(dir, page * 14L) { _, _ -> stuck.await(20, TimeUnit.SECONDS) })
        val feed = thread { file.append(all, all.size); file.finish(null) }
        try {
            val out = ByteArray(all.size)
            var pos = 0
            val from = System.nanoTime()
            while (pos < out.size) pos += file.read(pos.toLong(), out, pos, out.size - pos).also { check(it > 0) }
            assertTrue(System.nanoTime() - from < 5_000_000_000L)
            assertArrayEquals(all, out)
            feed.join(3000)
            assertFalse(feed.isAlive)
            assertNull("The replay is what gives way", file.windowUs())
        } finally {
            stuck.countDown()
            file.close()
            dir.delete()
        }
    }

    @Test fun memoryWaitsForAPausedViewer() {
        val all = signal() + signal() + signal() + signal() + signal()
        val file = ReplayFile.memoryOnly(true)
        val out = ByteArray(all.size)
        val first = 188 * 100
        file.append(all, first)
        var pos = file.read(0, out, 0, 4096)
        val rest = all.copyOfRange(first, all.size)
        val feed = thread { file.append(rest, rest.size); file.finish(null) }
        try {
            Thread.sleep(300)
            assertTrue(feed.isAlive)
            while (pos < out.size) pos += file.read(pos.toLong(), out, pos, minOf(65536, out.size - pos)).also { check(it > 0) }
            assertEquals(all.copyOf(signal().size).toList().hashCode(), out.copyOf(signal().size).toList().hashCode())
        } finally { file.close() }
    }

    private fun source(opens: MutableList<Long>, limit: Int, size: (Int) -> Int) = object : DataSource {
        private var raw = ByteArrayDataSource(signal())
        private var left = 0
        override fun addTransferListener(listener: androidx.media3.datasource.TransferListener) = Unit
        override fun open(dataSpec: DataSpec): Long {
            synchronized(opens) { opens.add(android.os.SystemClock.elapsedRealtime()) }
            if (opens.size > limit) throw IOException("Refused")
            raw = ByteArrayDataSource(signal())
            raw.open(dataSpec)
            left = size(opens.size)
            return C.LENGTH_UNSET.toLong()
        }
        override fun read(buffer: ByteArray, offset: Int, length: Int): Int {
            if (left <= 0) throw IOException("Reset")
            return raw.read(buffer, offset, minOf(length, left)).also { left -= it }
        }
        override fun getUri(): Uri? = raw.uri
        override fun close() = raw.close()
    }

    @Test fun aLostChannelReportsItInsteadOfStartingOver() {
        val opens = mutableListOf<Long>()
        val replay = SessionReplay(source(opens, 1) { 188 * 2000 }) { Files.createTempDirectory("eclipse-lost").toFile() }
        try {
            replay.open(DataSpec(Uri.parse("https://example.invalid/live.ts")))
            check(replay.read(ByteArray(4096), 0, 4096) > 0)
            replay.start()
            val clock = thread { repeat(400) { org.robolectric.shadows.ShadowSystemClock.advanceBy(java.time.Duration.ofMillis(200)); Thread.sleep(10) } }
            val block = ByteArray(65536)
            val problem = runCatching { while (replay.read(block, 0, block.size) >= 0) Unit }.exceptionOrNull()
            assertTrue("$problem", problem is FeedLost)
            // Again at once, then with growing pauses.
            assertTrue("$opens", opens.size in 6..16)
            clock.join(6000)
        } finally { replay.release() }
    }

    @Test fun holdBackFollowsThePieces() {
        fun list(piece: Int, count: Int, extra: String = "") = "#EXTM3U\n#EXT-X-VERSION:3\n$extra#EXT-X-TARGETDURATION:$piece\n" +
            (1..count).joinToString("") { "#EXTINF:$piece.0,\n$it.ts\n" }
        fun hold(text: String) = Regex("HOLD-BACK=([\\d.]+)").find(withHoldBack(text, 14.0))?.groupValues?.get(1)?.toDouble()
        assertEquals(30.0, hold(list(10, 6))!!, .01)
        assertEquals("One piece away from the end of a short list", 20.0, hold(list(10, 3))!!, .01)
        assertEquals(14.0, hold(list(2, 20))!!, .01)
        assertEquals(10.0, hold(list(10, 1))!!, .01)
        val own = list(4, 10, "#EXT-X-SERVER-CONTROL:HOLD-BACK=12.0\n")
        assertEquals(own, withHoldBack(own, 14.0))
        for (same in listOf(list(10, 6) + "#EXT-X-ENDLIST\n", "#EXTM3U\n#EXT-X-STREAM-INF:BANDWIDTH=1\na.m3u8\n", "nonsense"))
            assertEquals(same, withHoldBack(same, 14.0))
        assertEquals("#EXTM3U\r\n", withHoldBack(list(10, 6).replace("\n", "\r\n"), 14.0).substringBefore("#EXT-X-SERVER"))
    }

    @Test fun aServerThatRanDryGetsMoreTimeNext() {
        LiveCushion.forget()
        assertEquals(2_000L, LiveCushion.startMs("a"))
        LiveCushion.ranDry("a")
        assertEquals(3_500L, LiveCushion.startMs("a"))
        repeat(5) { LiveCushion.ranDry("a") }
        assertEquals(5_000L, LiveCushion.startMs("a"))
        assertEquals(2_000L, LiveCushion.startMs("b"))
        repeat(3) { LiveCushion.steady("a") }
        assertEquals(2_000L, LiveCushion.startMs("a"))
        assertEquals(2_000L, LiveCushion.startMs(null))
    }
}
