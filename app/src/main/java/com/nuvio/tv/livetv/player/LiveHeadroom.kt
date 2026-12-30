package com.nuvio.tv.livetv.player

import android.net.Uri
import androidx.annotation.OptIn
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DataSource
import androidx.media3.exoplayer.hls.HlsMediaSource
import androidx.media3.exoplayer.hls.playlist.DefaultHlsPlaylistParserFactory
import androidx.media3.exoplayer.hls.playlist.HlsMediaPlaylist
import androidx.media3.exoplayer.hls.playlist.HlsMultivariantPlaylist
import androidx.media3.exoplayer.hls.playlist.HlsPlaylist
import androidx.media3.exoplayer.hls.playlist.HlsPlaylistParserFactory
import androidx.media3.exoplayer.upstream.ParsingLoadable
import java.io.ByteArrayInputStream
import java.io.InputStream
import java.util.concurrent.ConcurrentHashMap

private val lengths = Regex("""#EXTINF:([\d.]+)""")
private val target = Regex("""#EXT-X-TARGETDURATION:([\d.]+)""")

/**
 * Many providers publish a live channel in 10 second pieces. Sitting a fixed 14 seconds behind live leaves
 * about one piece to spare, so a single late one stops the picture. Follow the HLS rule of three pieces
 * instead, but keep one piece away from the end of a short playlist. Providers that state their own
 * distance keep it.
 */
internal fun withHoldBack(playlist: String, least: Double): String {
    if ("#EXTINF" !in playlist || "#EXT-X-ENDLIST" in playlist || "#EXT-X-SERVER-CONTROL" in playlist ||
        "#EXT-X-START" in playlist || "#EXT-X-PLAYLIST-TYPE:VOD" in playlist) return playlist
    val piece = target.find(playlist)?.groupValues?.get(1)?.toDoubleOrNull()?.takeIf { it > 0 } ?: return playlist
    val first = playlist.indexOf('\n', playlist.indexOf("#EXTM3U").takeIf { it >= 0 } ?: return playlist)
    if (first < 0) return playlist
    val window = lengths.findAll(playlist).sumOf { it.groupValues[1].toDoubleOrNull() ?: 0.0 }
    val hold = minOf(maxOf(least, piece * 3), window - piece).coerceAtLeast(piece)
    return playlist.substring(0, first + 1) + "#EXT-X-SERVER-CONTROL:HOLD-BACK=" +
        String.format(java.util.Locale.US, "%.3f", hold) + "\n" + playlist.substring(first + 1)
}

@OptIn(UnstableApi::class)
internal fun liveHls(source: DataSource.Factory, least: Double): HlsMediaSource.Factory {
    val stock = DefaultHlsPlaylistParserFactory()
    fun wrap(parser: ParsingLoadable.Parser<HlsPlaylist>) = object : ParsingLoadable.Parser<HlsPlaylist> {
        override fun parse(uri: Uri, inputStream: InputStream): HlsPlaylist =
            parser.parse(uri, ByteArrayInputStream(withHoldBack(inputStream.readBytes().decodeToString(), least).toByteArray()))
    }
    return HlsMediaSource.Factory(source).setPlaylistParserFactory(object : HlsPlaylistParserFactory {
        override fun createPlaylistParser() = wrap(stock.createPlaylistParser())
        override fun createPlaylistParser(multivariantPlaylist: HlsMultivariantPlaylist, previousMediaPlaylist: HlsMediaPlaylist?) =
            wrap(stock.createPlaylistParser(multivariantPlaylist, previousMediaPlaylist))
    })
}

/**
 * A direct channel arrives no faster than it plays, so what is saved up before the first picture is all
 * there is to cover a slow moment. Start quickly, and save up more on servers that ran dry before.
 */
internal object LiveCushion {
    private val steps = longArrayOf(2_000, 3_500, 5_000)
    private val levels = ConcurrentHashMap<String, Int>()
    /** What to save up again after [stalls] in a row on one channel. A longer pause once beats a short one every minute. */
    fun refillMs(stalls: Int) = when { stalls <= 1 -> 4_500L; stalls == 2 -> 6_500L; else -> 8_000L }
    fun startMs(host: String?) = steps[host?.let { levels[it] } ?: 0]
    fun ranDry(host: String?) { if (host != null) levels[host] = minOf(steps.lastIndex, (levels[host] ?: 0) + 1) }
    fun steady(host: String?) { if (host != null) levels.computeIfPresent(host) { _, level -> (level - 1).takeIf { it > 0 } } }
    fun forget() = levels.clear()
}

/** Guide and playlist downloads step aside while a live channel has nothing left to play. */
internal object LivePriority {
    @Volatile var needed = false
    /** A channel is on the screen. A guide then takes about a third of the connection instead of all of it. */
    @Volatile var playing = false
    private const val MOST_MS = 15_000L

    /** Returns how long this download has stepped aside in total. */
    fun yieldTo(sofar: Long): Long {
        var waited = sofar
        while (needed && waited < MOST_MS) { Thread.sleep(100); waited += 100 }
        return waited
    }

    /** Lets a long guide download rest twice as long as it works, for up to [REST_MOST_MS] in total. */
    class Pace {
        private var began = 0L
        private var rested = 0L
        fun step(now: Long = System.nanoTime() / 1_000_000, sleep: (Long) -> Unit = Thread::sleep) {
            if (!playing || rested >= REST_MOST_MS) { began = 0L; return }
            if (began == 0L) { began = now; return }
            val worked = now - began
            if (worked < 50) return
            val rest = (worked * 2).coerceAtMost(400)
            sleep(rest)
            rested += rest
            began = 0L
        }
    }
    const val REST_MOST_MS = 4 * 60_000L
}
