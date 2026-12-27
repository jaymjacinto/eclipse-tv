package com.nuvio.tv.livetv.player

import android.net.Uri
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

internal fun replayBudget(available: Long): Long {
    if (available < RESERVE + 64 * MIB) return 0
    return minOf(8 * 1024 * MIB, (available - RESERVE) / 4 * 3)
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

/** One private, unlinked file. The TV reclaims it even if the app process dies.
 * The writer and reader run off the UI thread. Recent reads avoid flash entirely. */
internal class ReplayFile private constructor(
    private val dir: File, private val file: RandomAccessFile, private var capacity: Long
) {
    companion object {
        fun create(dir: File, limit: Long = replayBudget(dir.usableSpace)): ReplayFile? {
            if (limit < PAGE * 12L) return null
            val path = File.createTempFile("eclipse-live-", ".tmp", dir)
            val handle = try { RandomAccessFile(path, "rw") } finally { path.delete() }
            if (path.exists()) { handle.close(); path.delete(); return null }
            return ReplayFile(dir, handle, limit / PAGE * PAGE)
        }
    }

    val index = TransportIndex()
    private val hot = ByteArray(PAGE * 12)
    private val page = ByteArray(PAGE)
    private var fill = 0
    private var written = 0L
    private var nextSpaceCheck = 8 * MIB
    private val signal = Object()
    @Volatile private var tail = 0L
    @Volatile private var oldest = 0L
    @Volatile private var disk = true
    @Volatile private var closed = false
    @Volatile private var finished = false
    private var failure: IOException? = null

    fun append(data: ByteArray, count: Int) {
        var off = 0
        while (off < count && !closed) {
            val n = minOf(count - off, PAGE - fill)
            synchronized(signal) {
                data.copyInto(hot, (tail % hot.size).toInt(), off, off + n)
                tail += n
                signal.notifyAll()
            }
            if (disk) data.copyInto(page, fill, off, off + n)
            fill += n
            off += n
            if (fill == PAGE) {
                if (disk) storePage()
                fill = 0
            }
        }
    }

    private fun storePage() {
        try {
            if (written >= nextSpaceCheck && written < capacity) {
                nextSpaceCheck = written + 8 * MIB
                if (dir.usableSpace < RESERVE + 8 * MIB) capacity = written
            }
            synchronized(file) {
                if (closed) return
                if (written >= capacity) oldest = written + PAGE - capacity
                if (written % capacity == 0L) file.seek(0)
                else if (file.filePointer != written % capacity) file.seek(written % capacity)
                file.write(page)
            }
            index.index(page, PAGE, written, oldest)
            written += PAGE
        } catch (_: IOException) {
            // Storage can go away mid-tune. Leave the normal in-memory player running.
            disk = false
            synchronized(file) { runCatching { file.close() } }
        }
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
            try {
                while (!closed && !finished && position >= tail) signal.wait()
            } catch (_: InterruptedException) { throw InterruptedIOException() }
            if (closed) return -1
            if (position >= tail) { failure?.let { throw it }; return -1 }
            if (position >= tail - hot.size) {
                val start = (position % hot.size).toInt()
                val n = minOf(length, hot.size - start, (tail - position).toInt())
                hot.copyInto(dst, offset, start, start + n)
                return n
            }
        }
        synchronized(file) {
            if (closed) return -1
            if (!disk || position < oldest) throw IOException("Replay window expired")
            val address = position % capacity
            file.seek(address)
            return file.read(dst, offset, minOf(length.toLong(), capacity - address, tail - position).toInt())
        }
    }

    fun finish(error: IOException?) = synchronized(signal) {
        failure = error
        finished = true
        signal.notifyAll()
    }

    fun close() {
        synchronized(signal) { closed = true; signal.notifyAll() }
        synchronized(file) { runCatching { file.close() } }
    }
}

/**
 * Keep one upstream connection through seeks. Wait until Media3 positively identifies
 * an unbounded TS before starting the writer. During sniffing only save a small prefix.
 */
@OptIn(UnstableApi::class)
internal class SessionReplay(private val upstream: DataSource, private val directory: () -> File) :
    DataSource by upstream {
    private var prefix: ByteArray? = null
    private var cursor = 0L
    private var uri: Uri? = null
    private var headers = emptyMap<String,List<String>>()
    private val gate = Object()
    private var suspended = false
    private val feedClosed = AtomicBoolean()
    @Volatile private var released = false
    @Volatile var cache: ReplayFile? = null
        private set

    override fun open(dataSpec: DataSpec): Long {
        cursor = dataSpec.position
        if (cache != null) return C.LENGTH_UNSET.toLong()
        val size = upstream.open(dataSpec)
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
        val replay = try { ReplayFile.create(directory()) } catch (_: Exception) { null } ?: return
        replay.append(bytes, cursor.toInt())
        cache = replay
        thread(name = "Eclipse Live TV", isDaemon = true) {
            var error: IOException? = null
            try {
                val block = ByteArray(32 * 1024)
                while (!released) {
                    synchronized(gate) { while (suspended && !released) gate.wait() }
                    if (released) break
                    val n = upstream.read(block, 0, block.size)
                    if (n < 0) break
                    replay.append(block, n)
                }
            } catch (e: Exception) {
                error = IOException("Live feed interrupted", e)
            } finally {
                replay.finish(error)
                closeFeed()
            }
        }
    }

    fun background(value: Boolean) = synchronized(gate) {
        suspended = value
        gate.notifyAll()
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
        if (!feedClosed.get()) Dispatchers.IO.asExecutor().execute { closeFeed() }
    }
}
