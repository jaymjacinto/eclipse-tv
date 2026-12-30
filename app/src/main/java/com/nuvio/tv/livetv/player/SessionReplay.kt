package com.nuvio.tv.livetv.player

import android.net.Uri
import android.os.SystemClock
import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DataSpec
import java.io.File
import java.io.IOException
import java.io.InterruptedIOException
import java.io.RandomAccessFile
import java.util.TreeMap
import java.util.concurrent.atomic.AtomicBoolean
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.asExecutor
import kotlin.concurrent.thread

private const val MIB = 1024L * 1024
private const val RESERVE = 512 * MIB
private const val PAGE = 188 * 256
private const val PREROLL_US = 5_000_000L
private const val JUMP = 5 * 90_000L
private const val CLOCK = 1L shl 33
private const val STALE_NS = 30_000_000_000L

internal fun replayBudget(available: Long): Long {
    if (available < RESERVE + 64 * MIB) return 0
    return minOf(8 * 1024 * MIB, (available - RESERVE) / 4 * 3)
}

/**
 * Keep one continuous clock across ad breaks, encoder restarts and new connections. The player
 * and the seek index then agree on every time. Packets stay untouched until a channel's clock jumps.
 */
internal class TransportClock {
    private val seen = LongArray(8192) { -1L }
    private var newest = -1L
    private var shift = 0L
    private var previous = 0L

    // What was sent last on each track, on the channel's own clock.
    private val sent = LongArray(8192) { -1L }
    private val counter = IntArray(8192) { -1 }
    private val turn = IntArray(8192)
    private val held = BooleanArray(8192)
    // The picture track (sound for radio) shows where a new connection picks up.
    private var guide = -1
    private var picture = false
    private var keyed = false
    // Recent pictures: when each one was sent, and a fingerprint of what it shows.
    private val times = LongArray(4096) { -1L }
    private val prints = LongArray(4096)
    private var mark = 0
    private val open = BooleanArray(8192)

    // Video that may repeat what was already sent. The caller holds it back until this is settled.
    private var look = false
    private var inside = false
    private val jumped = BooleanArray(8192)
    private var looks = 0
    private var tail = 0
    private var trails = ArrayList<Trail>()
    private class Trail(var next: Int, val offset: Long, var run: Int, var last: Long, var distinct: Int)
    private var join = Join.NONE
    private var restart = false
    private var ticks = 0L
    private var patience = 0
    // How much of the new connection the viewer already has, in clock ticks.
    private var repeatAll = 0L
    private var repeatLeft = 0L
    /** Media received so far. A recording arrives far faster than it plays, a live channel can't. */
    val receivedMs get() = ticks / 90
    /** A new connection has not reached the first picture that continues the old one yet. */
    val joining get() = !inside && join != Join.NONE && guide >= 0 && held[guide]
    /** Hold back every packet that [examine] returns true for, and pass them on once this turns false. */
    val looking get() = look

    private enum class Join { NONE, SEARCH, OVERLAP, AHEAD, NEW }
    private var overlapSince = -1L

    /** The next packet comes from a new connection to the same channel. */
    fun rejoin() {
        if (guide < 0) return
        join = Join.SEARCH
        patience = 150
        for (i in held.indices) held[i] = sent[i] >= 0
        overlapSince = -1L
        startLooking(false)
    }

    private fun startLooking(sameConnection: Boolean) {
        look = true
        inside = sameConnection
        looks = 0
        tail = 0
        trails.clear()
        jumped.fill(!sameConnection)
    }

    /**
     * Servers re-send the last seconds after a hiccup, on a new connection or in the middle of the same one, and
     * often with a new clock. Compare the pictures themselves, so the viewer doesn't see those seconds twice.
     * True means the packet is not decided yet and must be held back.
     */
    fun examine(data: ByteArray, at: Int): Boolean {
        if (guide < 0) return false
        val pid = ((data[at + 1].toInt() and 31) shl 8) or (data[at + 2].toInt() and 255)
        val p = timed(data, at)
        if (p < 0) return look && jumped[pid]
        val time = decodeTime(data, at, p)
        if (!look) {
            if (sent[pid] < 0 || held[pid] || held[guide] || near(time, sent[pid], 90_000L) ||
                near(time, sent[guide], 90_000L)) return false
            startLooking(true)
        }
        if (!jumped[pid]) {
            // The last packets from before the jump. Sound and picture cross it at slightly different bytes.
            if (sent[pid] < 0 || near(time, sent[pid], 45_000L)) {
                if (pid == guide && ++tail > MOST_LOOKS) settled(null)
                return false
            }
            jumped[pid] = true
        }
        if (pid == guide) compare(time, content(data, at, p))
        return true
    }

    // Captions can be silent for a while, so compare with the picture's clock as well.
    private fun near(time: Long, last: Long, back: Long) = gap(time, last) in -back..JUMP

    private fun compare(time: Long, print: Long) {
        // The same picture at the same time already tells where a new connection continues.
        if (!inside && looks == 0 && known(time, print)) return settled(null)
        val from = maxOf(0, mark - times.size)
        val still = trails.filterTo(ArrayList()) {
            it.next < mark && prints[it.next and times.size - 1] == print &&
                kotlin.math.abs(gap(gap(time, times[it.next and times.size - 1]), it.offset)) <= 180
        }
        for (t in still) { t.next++; t.run++; if (print != t.last) t.distinct++; t.last = print }
        // A channel can loop a clip. Only the last half minute counts as sent again.
        for (i in from until mark) if (prints[i and times.size - 1] == print &&
            gap(sent[guide], times[i and times.size - 1]) <= 30 * 90_000L && still.none { it.next == i + 1 })
            still.add(Trail(i + 1, gap(time, times[i and times.size - 1]), 1, print, 1))
        trails = still
        looks++
        val sure = still.filter { it.run >= 8 && it.distinct >= 5 }
        when {
            sure.size == 1 -> settled(sure[0])
            looks >= MOST_LOOKS || looks >= 12 && still.none { it.run >= 3 } -> settled(null)
        }
    }

    /** Also when nothing more can be compared, such as at the end of the feed. */
    fun giveUp() { if (look) settled(null) }

    private fun settled(match: Trail?) {
        look = false
        trails.clear()
        if (match == null) {
            // Another programme or a restarted clock. Let the usual clock repair handle it.
            if (inside) sent.fill(-1L)
            return
        }
        val offset = match.offset
        if (offset != 0L) {
            for (i in sent.indices) if (sent[i] >= 0) sent[i] = (sent[i] + offset) and (CLOCK - 1)
            for (i in times.indices) if (times[i] >= 0) times[i] = (times[i] + offset) and (CLOCK - 1)
            shift -= offset
            previous = shift
        }
        for (i in held.indices) held[i] = sent[i] >= 0
        join = Join.OVERLAP
        overlapSince = -1L
        repeatAll = 0L
    }

    private fun known(time: Long, print: Long): Boolean {
        for (i in times.indices) if (times[i] == time && prints[i] == print) return true
        return false
    }

    /** Where the timed header starts inside the packet, or -1. */
    private fun timed(data: ByteArray, at: Int): Int {
        fun u(j: Int) = data[at + j].toInt() and 255
        if (u(1) and 0xc0 != 0x40 || u(3) and 0xd0 != 0x10) return -1
        val p = 4 + if (u(3) and 32 != 0) u(4) + 1 else 0
        return if (p + 14 <= 188 && u(p) == 0 && u(p+1) == 0 && u(p+2) == 1 && u(p+6) and 0xc0 == 0x80 &&
            u(p+7) and 128 != 0 && u(p+8) >= 5) p else -1
    }

    // Decode time when there is one: it always moves forward.
    private fun decodeTime(data: ByteArray, at: Int, p: Int): Long {
        fun u(j: Int) = data[at + j].toInt() and 255
        return stamp(data, at + p + if (u(p+7) and 64 != 0 && u(p+8) >= 10 && p + 19 <= 188) 14 else 9)
    }

    private fun content(data: ByteArray, at: Int, p: Int): Long {
        val from = p + 9 + (data[at + p + 8].toInt() and 255)
        var print = 7L
        for (j in minOf(188, from) until minOf(188, from + 96)) print = print * 31 + (data[at + j].toInt() and 255)
        return print
    }

    /**
     * Skipping repeated video takes as long as the server needs to send it. The player shows what it has saved up
     * meanwhile ([spare] ms). If that can't last, continue from here, even if a few seconds repeat.
     */
    fun settle(now: Long, spare: Long) {
        if (join != Join.OVERLAP || !held[guide] || look) return
        if (overlapSince < 0) { overlapSince = now; repeatAll = maxOf(0L, repeatLeft) }
        val age = now - overlapSince
        if (age < 1_000) return
        val left = maxOf(0L, repeatLeft)
        if (left.toDouble() * age <= (repeatAll - left).toDouble() * (spare + 3_000)) return
        join = Join.NEW
        restart = true
    }
    /** Skipping repeated video right now. */
    val skipping get() = join == Join.OVERLAP

    // Signed distance on the wrapping 33-bit clock.
    private fun gap(a: Long, b: Long) = ((a - b + CLOCK / 2) and (CLOCK - 1)) - CLOCK / 2

    private fun stamp(data: ByteArray, p: Int): Long {
        fun u(j: Int) = data[p + j].toLong() and 255
        return ((u(0) and 14) shl 29) or (u(1) shl 22) or ((u(2) and 254) shl 14) or (u(3) shl 7) or (u(4) shr 1)
    }

    private fun move(data: ByteArray, p: Int, by: Long) {
        val t = (stamp(data, p) + by) and (CLOCK - 1)
        // Keep the marker bits and the PTS/DTS prefix.
        data[p] = ((data[p].toInt() and 0xf1) or ((t shr 29).toInt() and 14)).toByte()
        data[p+1] = (t shr 22).toByte()
        data[p+2] = ((data[p+2].toInt() and 1) or ((t shr 14).toInt() and 254)).toByte()
        data[p+3] = (t shr 7).toByte()
        data[p+4] = ((data[p+4].toInt() and 1) or ((t shl 1).toInt() and 254)).toByte()
    }

    /** One 188-byte packet starting at [at]. False drops a packet the viewer already has. */
    fun pass(data: ByteArray, at: Int): Boolean {
        fun u(j: Int) = data[at + j].toInt() and 255
        val pid = ((u(1) and 31) shl 8) or u(2)
        val adapted = u(3) and 32 != 0
        val p = timed(data, at)
        if (p >= 0) {
            val time = decodeTime(data, at, p)
            val id = u(p+3)
            if (!picture && (id in 0xe0..0xef || guide < 0 && id in 0xc0..0xdf)) {
                guide = pid
                picture = id >= 0xe0
            }
            val key = adapted && u(4) > 0 && u(5) and 0x40 != 0
            val print = if (pid == guide) content(data, at, p) else 0L
            if (held[pid]) {
                open[pid] = release(pid, time, key, print)
                if (!open[pid]) return false
                // Sound from just before a repeat can arrive after its first picture. Keep watching until the picture is back.
                held[pid] = join == Join.OVERLAP && pid != guide && held[guide]
                // Announce the cut, so the reader drops the half picture the old connection left behind.
                turn[pid] = (counter[pid] + 2 - (u(3) and 15)) and 15
            }
            if (pid == guide) {
                keyed = keyed || key
                times[mark and times.size - 1] = time
                prints[mark and times.size - 1] = print
                mark = if (mark == Int.MAX_VALUE) times.size else mark + 1
                if (sent[pid] >= 0) gap(time, sent[pid]).let { if (it in 1..JUMP) ticks += it }
            }
            sent[pid] = time
            fix(data, at)
        } else if (held[pid] && !open[pid]) return false
        if (turn[pid] != 0) data[at+3] = ((u(3) and 0xf0) or ((u(3) + turn[pid]) and 15)).toByte()
        counter[pid] = u(3) and 15
        return true
    }

    private fun release(pid: Int, time: Long, key: Boolean, print: Long): Boolean {
        val ahead = gap(time, sent[pid])
        if (pid == guide) {
            if (join == Join.SEARCH || join == Join.OVERLAP) {
                repeatLeft = -ahead
                join = when {
                    known(time, print) || join == Join.OVERLAP && ahead in -MOST_REPEAT..0 -> Join.OVERLAP
                    // Past the old connection's last picture, on the same clock.
                    ahead in 1..60 * 90_000L -> Join.AHEAD
                    else -> Join.NEW.also { restart = true }
                }
            }
            return when (join) {
                Join.OVERLAP -> ahead >= 0
                // A picture in the middle of a group would show blocks until the next full one.
                else -> !keyed || key || --patience < 0
            }
        }
        return when (join) {
            Join.SEARCH -> false
            // The first picture sets the new clock.
            Join.NEW -> !held[guide]
            else -> ahead > 0
        }
    }

    private companion object {
        const val MOST_LOOKS = 60
        const val MOST_REPEAT = 60 * 90_000L
    }

    private fun fix(data: ByteArray, at: Int) {
        fun u(j: Int) = data[j].toInt() and 255
        if (u(at+1) and 0xc0 != 0x40 || u(at+3) and 0xd0 != 0x10) return
        val end = at + 188
        val p = at + 4 + if (u(at+3) and 32 != 0) u(at+4) + 1 else 0
        if (p+14 > end || u(p) != 0 || u(p+1) != 0 || u(p+2) != 1 || u(p+6) and 0xc0 != 0x80 ||
            u(p+7) and 128 == 0 || u(p+8) < 5) return
        val main = u(p+3) in 0xc0..0xef || u(p+3) == 0xfd
        if (!main && u(p+3) != 0xbd) return
        val pts = stamp(data, p+9)
        val pid = ((u(at+1) and 31) shl 8) or u(at+2)
        val last = seen[pid].takeIf { it >= 0 } ?: newest
        var by = shift
        if (last >= 0) {
            // Audio and video cross a break at slightly different bytes. Either clock can still arrive.
            fun off(s: Long) = minOf(kotlin.math.abs(gap(pts + s, last)), kotlin.math.abs(gap(pts + s, newest)))
            if (off(previous) < off(by)) by = previous
            if (main && (restart || off(by) > JUMP)) {
                previous = shift
                // A track that was silent for a while must not pull the clock back.
                shift = (if (kotlin.math.abs(gap(last, newest)) > JUMP) newest else last) + 3_600L - pts
                by = shift
                if (restart) previous = shift
                restart = false
            }
        }
        if (by != 0L) {
            move(data, p+9, by)
            if (u(p+7) and 64 != 0 && u(p+8) >= 10 && p+19 <= end) move(data, p+14, by)
        }
        if (main) {
            newest = (pts + by) and (CLOCK - 1)
            seen[pid] = newest
        }
    }
}

/**
 * Sparse PTS index for a progressive MPEG transport stream. Keep absolute byte positions
 * even as the file rolls. Media3's original extractor retains the timestamp offset and
 * finds the exact samples after it reads the short keyframe lead-in.
 */
internal class TransportIndex {
    private val points = TreeMap<Long,Long>()
    private var pid = -1
    private var lastPts = -1L
    private var ticks = 0L
    private var lastPointUs = -1_000_000L
    @Volatile var startUs = 0L
        private set
    @Volatile var endUs = 0L
        private set

    fun index(data: ByteArray, length: Int, base: Long, oldest: Long) {
        var i = 0
        fun u(j: Int) = data[j].toInt() and 255
        while (i + 188 <= length) {
            if (u(i) != 0x47) { i++; continue }
            val at = i
            i += 188
            if (u(at+1) and 0xc0 != 0x40 || u(at+3) and 0xd0 != 0x10) continue
            val id = ((u(at+1) and 31) shl 8) or u(at+2)
            if (pid >= 0 && id != pid) continue
            val p = at + 4 + if (u(at+3) and 32 != 0) u(at+4) + 1 else 0
            if (p+14 > i || u(p)!=0 || u(p+1)!=0 || u(p+2)!=1 ||
                u(p+3) !in 0xc0..0xef || u(p+7) and 128 == 0 || u(p+8)<5) continue
            pid = id
            val pts = ((u(p+9).toLong() and 14) shl 29) or (u(p+10).toLong() shl 22) or
                ((u(p+11).toLong() and 254) shl 14) or (u(p+12).toLong() shl 7) or (u(p+13).toLong() shr 1)
            if (lastPts >= 0) {
                // 33-bit timestamps wrap. B frames can also arrive slightly out of order.
                val diff = ((pts - lastPts + (1L shl 32)) and 0x1ffffffffL) - (1L shl 32)
                if (diff !in 1..900_000) continue
                ticks += diff
            }
            lastPts = pts
            val us = ticks * 100 / 9
            if (us - lastPointUs >= 500_000L) {
                synchronized(points) { points[us] = if (us == 0L) 0L else base + at }
                lastPointUs = us
            }
            endUs = us
        }
        if (oldest > 0) synchronized(points) {
            while ((points.firstEntry()?.value ?: Long.MAX_VALUE) < oldest) points.pollFirstEntry()
            startUs = (points.firstEntry()?.key ?: endUs) + PREROLL_US + 1_000_000L
        }
    }

    fun offset(timeUs: Long): Long = synchronized(points) {
        points.floorEntry(timeUs - PREROLL_US)?.value ?: points.firstEntry()?.value ?: 0L
    }
}

private const val RING = PAGE * 180
internal class FeedLost(message: String, cause: Throwable? = null) : IOException(message, cause)

/**
 * The live feed as the player reads it. Recent video stays in memory, where the download, the player and
 * the TV's storage can each work at their own pace. A second thread copies it to one private, unlinked
 * file, which the TV reclaims even if the app process dies. Slow storage never holds up the download.
 */
internal class ReplayFile private constructor(
    private val dir: File?, private val file: RandomAccessFile?, private var capacity: Long, private val size: Int,
    private val write: (RandomAccessFile, ByteArray) -> Unit = RandomAccessFile::write
) {
    companion object {
        fun create(dir: File, limit: Long = replayBudget(dir.usableSpace),
            write: (RandomAccessFile, ByteArray) -> Unit = RandomAccessFile::write): ReplayFile? {
            if (limit < PAGE * 12L) return null
            val path = File.createTempFile("eclipse-live-", ".tmp", dir)
            val handle = try { RandomAccessFile(path, "rw") } finally { path.delete() }
            if (path.exists()) { handle.close(); path.delete(); return null }
            val capacity = limit / PAGE * PAGE
            return ReplayFile(dir, handle, capacity, minOf(RING.toLong(), capacity).toInt(), write)
        }

        /** No rewinding. The feed still survives a dropped connection. */
        fun memoryOnly(small: Boolean) = ReplayFile(null, null, 0, if (small) RING / 4 else RING)

        // Changing channels reuses one block of memory instead of leaving 8 MB to clean up each time.
        private var spare: ByteArray? = null
        private fun take(size: Int): ByteArray = synchronized(this) {
            spare?.takeIf { it.size == size }?.also { spare = null }
        } ?: ByteArray(size)
        private fun give(block: ByteArray) = synchronized(this) { if (block.size == RING) spare = block }
    }

    val index = TransportIndex()
    private var hot = take(size)
    private val clock = TransportClock()
    private val work = ByteArray(188 * 176)
    private var held = 0
    private val signal = Object()
    @Volatile private var tail = 0L
    @Volatile private var written = 0L
    @Volatile private var oldest = 0L
    @Volatile private var disk = file != null
    @Volatile private var closed = false
    @Volatile private var finished = false
    private var failure: IOException? = null
    private var reader = -1L
    private var starving = false
    // Storage is full, and the next page would overwrite what a paused viewer needs.
    private var full = false
    /** Called while the player waits for data that isn't here yet. */
    @Volatile var waiting: (() -> Unit)? = null
    /** The feed waited so long for a paused viewer or a hidden app that its newest picture is no longer live. */
    @Volatile var stale = false
        private set
    fun expire() { stale = true }

    val receivedMs get() = clock.receivedMs
    val joining get() = clock.joining
    val skipping get() = clock.skipping
    fun rejoin() { held = 0; undecided.reset(); ready.reset(); clock.rejoin() }
    fun settle(now: Long, spare: Long) = clock.settle(now, spare)

    // Packets that wait until it is clear whether they repeat something.
    private class Pending : java.io.ByteArrayOutputStream() { val bytes: ByteArray get() = buf }
    private val undecided = Pending()
    // Which of them come from before the jump. They only wait to keep the order.
    private val ready = Pending()
    private fun decide() {
        var kept = 0
        val data = undecided.bytes
        val done = ready.bytes
        for (i in 0 until undecided.size() step 188) if (done[i / 188].toInt() == 1 || clock.pass(data, i)) {
            if (kept != i) data.copyInto(data, kept, i, i + 188)
            kept += 188
        }
        store(data, kept)
        undecided.reset()
        ready.reset()
    }

    init {
        if (file != null) thread(name = "Eclipse replay", isDaemon = true, priority = Thread.NORM_PRIORITY - 1) { save(file) }
    }

    /** Network reads split packets anywhere. Hold back an incomplete one until the rest arrives. */
    fun append(data: ByteArray, count: Int) {
        var off = 0
        while (off < count && !closed) {
            val n = minOf(count - off, work.size - held)
            data.copyInto(work, held, off, off + n)
            off += n
            held += n
            var i = 0
            var kept = 0
            while (i + 188 <= held) {
                val packet = work[i] == 0x47.toByte()
                val step = if (packet) 188 else 1
                val repeat = packet && clock.examine(work, i)
                if (repeat || packet && clock.looking) {
                    if (repeat || clock.pass(work, i)) {
                        undecided.write(work, i, 188)
                        ready.write(if (repeat) 0 else 1)
                    }
                    if (undecided.size() > 6 * MIB) clock.giveUp()
                    i += 188
                    if (!clock.looking) { store(work, kept); kept = 0; decide() }
                    continue
                }
                if (!clock.looking && undecided.size() > 0) { store(work, kept); kept = 0; decide() }
                if (!packet || clock.pass(work, i)) {
                    if (kept != i) work.copyInto(work, kept, i, i + step)
                    kept += step
                }
                i += step
            }
            store(work, kept)
            work.copyInto(work, 0, i, held)
            held -= i
        }
    }

    private fun store(data: ByteArray, count: Int) {
        var off = 0
        while (off < count) synchronized(signal) {
            val n = minOf(count - off, PAGE, size - (tail % size).toInt())
            makeRoom(n)
            if (closed) return
            data.copyInto(hot, (tail % size).toInt(), off, off + n)
            tail += n
            off += n
            signal.notifyAll()
        }
    }

    private fun makeRoom(n: Int) {
        val from = System.nanoTime()
        val needed = tail + n - size
        while (!closed) {
            // Storage is this far behind and the player has nothing left. Keep the picture, drop the replay.
            if (disk && needed > written && starving && !full) disk = false
            if (if (disk) needed <= written else reader !in 0L until needed) return
            signal.wait(250)
            if ((full || !disk) && System.nanoTime() - from >= STALE_NS) stale = true
        }
    }

    private fun save(file: RandomAccessFile) {
        val page = ByteArray(PAGE)
        var nextSpaceCheck = 8 * MIB
        try {
            while (true) {
                synchronized(signal) {
                    while (!closed && disk && tail - written < PAGE) signal.wait()
                    if (closed || !disk) return
                    val from = (written % size).toInt()
                    hot.copyInto(page, 0, from, from + PAGE)
                }
                if (written >= nextSpaceCheck && written < capacity) {
                    nextSpaceCheck = written + 8 * MIB
                    if (checkNotNull(dir).usableSpace < RESERVE + 8 * MIB) capacity = written
                }
                if (written >= capacity) waitForReader(written + PAGE - capacity)
                synchronized(file) {
                    if (closed) return
                    if (written >= capacity) oldest = written + PAGE - capacity
                    if (written % capacity == 0L) file.seek(0)
                    else if (file.filePointer != written % capacity) file.seek(written % capacity)
                    write(file, page)
                }
                index.index(page, PAGE, written, oldest)
                synchronized(signal) { written += PAGE; signal.notifyAll() }
            }
        } catch (_: IOException) {
            // Storage can go away mid-tune. The player carries on from memory.
        } finally {
            synchronized(signal) { disk = false; signal.notifyAll() }
            synchronized(file) { runCatching { file.close() } }
        }
    }

    /**
     * The next page would overwrite what a paused player needs on resume. Stop reading the
     * channel until playback moves on. Loading resumes from slightly before its last read.
     */
    private fun waitForReader(next: Long) = synchronized(signal) {
        while (!closed && reader in 0L until next + PAGE * 2) {
            full = true
            signal.wait(1_000L)
        }
        full = false
    }

    fun windowUs(): LongRange? {
        val end = index.endUs
        val start = index.startUs
        if (!disk || closed || end <= start) return null
        return start..end
    }

    fun read(position: Long, dst: ByteArray, offset: Int, length: Int): Int {
        if (length == 0) return 0
        synchronized(signal) {
            reader = position
            signal.notifyAll()
            try {
                while (!closed && !finished && position >= tail) {
                    starving = true
                    signal.wait(250)
                    if (position >= tail) waiting?.invoke()
                }
            } catch (_: InterruptedException) { throw InterruptedIOException() }
            finally { starving = false }
            if (closed) return -1
            if (position >= tail) { failure?.let { throw it }; return -1 }
            if (position >= tail - size) {
                val start = (position % size).toInt()
                val n = minOf(length, size - start, (tail - position).toInt())
                hot.copyInto(dst, offset, start, start + n)
                return n
            }
        }
        if (file == null) throw FeedLost("Live buffer expired")
        synchronized(file) {
            if (closed) return -1
            if (!disk || position < oldest) throw FeedLost("Replay window expired")
            val address = position % capacity
            file.seek(address)
            return file.read(dst, offset, minOf(length.toLong(), capacity - address, written - position).toInt())
        }
    }

    fun finish(error: IOException?) {
        clock.giveUp()
        if (undecided.size() > 0) decide()
        if (held > 0 && !clock.joining) store(work, held)
        held = 0
        synchronized(signal) {
            // Let storage catch up, so everything received can still be replayed.
            while (!closed && disk && tail - written >= PAGE) signal.wait(250)
            failure = error
            finished = true
            signal.notifyAll()
        }
    }

    fun close(): Unit = synchronized(signal) {
        if (closed) return
        closed = true
        give(hot)
        hot = ByteArray(0)
        signal.notifyAll()
    }
}

/**
 * Keep one feed through seeks and dropped connections. Wait until Media3 positively identifies
 * an unbounded TS before starting it. During sniffing only save a small prefix.
 */
@OptIn(UnstableApi::class)
internal class SessionReplay(
    private val upstream: DataSource,
    private val small: Boolean = false,
    /** Ends a silent connection from another thread. */
    private val hangUp: (() -> Unit)? = null,
    /** Null keeps the feed alive without a replay file. */
    private val directory: (() -> File)?
) : DataSource by upstream {
    private var prefix: ByteArray? = null
    private var cursor = 0L
    private var address: DataSpec? = null
    private var uri: Uri? = null
    private var headers = emptyMap<String,List<String>>()
    private val gate = Object()
    private var suspended = false
    private var hiddenAt = 0L
    private val feedClosed = AtomicBoolean()
    @Volatile private var released = false
    // When the connection last delivered something. NOBODY while there is none.
    @Volatile private var heardAt = NOBODY
    /** How long the player can go on with what it has. */
    @Volatile var spareMs = 0L
    @Volatile var cache: ReplayFile? = null
        private set

    override fun open(dataSpec: DataSpec): Long {
        cursor = dataSpec.position
        if (cache != null) return C.LENGTH_UNSET.toLong()
        val size = upstream.open(dataSpec)
        address = dataSpec
        uri = upstream.uri
        headers = upstream.responseHeaders
        if (size == C.LENGTH_UNSET.toLong() && cursor == 0L) prefix = ByteArray(128 * 1024)
        return size
    }

    override fun getUri() = uri
    override fun getResponseHeaders() = headers

    override fun read(buffer: ByteArray, offset: Int, length: Int): Int {
        val saved = cache
        val n = saved?.read(cursor, buffer, offset, length) ?: upstream.read(buffer, offset, length)
        if (n > 0) {
            prefix?.let {
                if (cursor + n <= it.size) buffer.copyInto(it, cursor.toInt(), offset, offset + n)
                else prefix = null
            }
            cursor += n
        }
        return n
    }

    @Synchronized fun start() {
        val bytes = prefix ?: return
        prefix = null
        if (released) return
        val replay = try { directory?.let { ReplayFile.create(it()) } } catch (_: Exception) { null }
            ?: ReplayFile.memoryOnly(small)
        replay.append(bytes, cursor.toInt())
        replay.waiting = ::nudge
        cache = replay
        thread(name = "Eclipse Live TV", isDaemon = true) {
            var error: IOException? = null
            try { error = download(replay) }
            catch (e: Exception) { error = FeedLost("Live feed interrupted", e) }
            finally {
                replay.finish(error)
                closeFeed()
            }
        }
    }

    private fun now() = SystemClock.elapsedRealtime()

    /**
     * Providers drop long connections, and Wi-Fi hiccups. Connect again at once, while the player still has
     * video to show, and continue at the same picture. Returns null at the end of a recording.
     */
    private fun download(replay: ReplayFile): IOException? {
        val block = ByteArray(32 * 1024)
        val started = now()
        var connected = true
        var connectedAt = started
        var lostAt = 0L
        var tries = 0
        heardAt = started
        while (true) {
            synchronized(gate) {
                val hidden = suspended
                while (suspended && !released) { gate.wait(); if (connected) heardAt = now() }
                // Time spent hidden doesn't count as trying.
                if (hidden && !connected) { lostAt = 0L; tries = 0 }
            }
            if (released) return null
            var problem: Exception? = null
            try {
                if (!connected) {
                    upstream.open(checkNotNull(address))
                    replay.rejoin()
                    connected = true
                    connectedAt = now()
                    heardAt = connectedAt
                }
                val n = upstream.read(block, 0, block.size)
                if (n >= 0) {
                    heardAt = now()
                    replay.append(block, n)
                    val age = now() - connectedAt
                    if (!replay.joining) {
                        lostAt = 0L
                        if (age > 10_000) tries = 0
                    } else if (age > 8_000 && !replay.skipping) throw IOException("The new connection has other tracks")
                    replay.settle(now(), spareMs)
                    continue
                }
                if (replay.receivedMs - (now() - started) > RECORDING_MS) return null
            } catch (e: Exception) { problem = e }
            if (released) return null
            connected = false
            heardAt = NOBODY
            val lost = now()
            if (lostAt == 0L) lostAt = lost
            if (lost - lostAt > GIVE_UP_MS) return FeedLost("Live feed interrupted", problem)
            runCatching { upstream.close() }
            val wait = longArrayOf(0, 500, 1_000, 2_000).getOrElse(tries++) { 3_000 }
            synchronized(gate) { while (!released && now() - lost < wait) gate.wait(20) }
        }
    }

    /** The player has run dry on a connection that went quiet. A new one recovers sooner. */
    private fun nudge() {
        val heard = heardAt
        if (hangUp == null || heard == NOBODY || now() - heard < QUIET_MS) return
        heardAt = NOBODY
        hangUp.invoke()
    }

    /** Nobody reads the feed while the app is hidden, so afterwards its connection holds old pictures. */
    fun background(value: Boolean) = synchronized(gate) {
        val now = SystemClock.elapsedRealtime()
        if (value && !suspended) hiddenAt = now
        if (!value && suspended && now - hiddenAt >= STALE_NS / 1_000_000) cache?.expire()
        suspended = value
        gate.notifyAll()
    }

    /**
     * Providers allow only so many connections. Give this one back while the app stays hidden; the feed
     * opens a new one by itself once the app returns.
     */
    fun letGo() {
        if (!synchronized(gate) { suspended }) return
        heardAt = NOBODY
        hangUp?.invoke()
    }

    override fun close() {
        prefix = null
        if (cache == null) upstream.close()
    }

    private fun closeFeed() {
        if (feedClosed.compareAndSet(false, true)) runCatching { upstream.close() }
    }

    @Synchronized fun release() {
        released = true
        background(false)
        val replay = cache ?: return
        replay.close()
        // Cancel a stalled socket promptly on channel changes. A seek only closes
        // the reader and must leave this connection in place.
        hangUp?.invoke()
        if (!feedClosed.get()) Dispatchers.IO.asExecutor().execute { closeFeed() }
    }

    private companion object {
        const val NOBODY = -1L
        const val QUIET_MS = 5_000L
        const val GIVE_UP_MS = 25_000L
        const val RECORDING_MS = 75_000L
    }
}
