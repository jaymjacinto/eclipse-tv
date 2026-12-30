package com.nuvio.tv.live

import okhttp3.Interceptor
import okhttp3.Response
import org.xmlpull.v1.XmlPullParser
import java.io.BufferedInputStream
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.io.SequenceInputStream
import java.util.concurrent.ConcurrentHashMap
import java.util.zip.GZIPInputStream

internal const val DEFAULT_AGENT = "Eclipse TV"

/** A download or an unpacked guide went over its size limit. */
internal class TooLarge : IOException("Too large")

internal fun InputStream.isGzip(): Boolean {
    mark(2)
    val gzip = read() == 31 && read() == 139
    reset()
    return gzip
}

/** What a server calls this version of a guide. Asking with it costs nothing when nothing changed. */
internal data class GuideTag(val value: String, val dated: Boolean)

private const val DOWNLOAD_LIMIT = 600L shl 20
private const val UNPACKED_LIMIT = 3L shl 30
private const val SPARE_SPACE = 200L shl 20

/**
 * Save the guide first, then read it. Reading a very large guide takes minutes on a TV, and a
 * server doesn't keep a connection open that long. When storage is short, the rest of the guide is
 * read straight from the connection.
 */
internal fun loadGuide(url: String, agent: String, folder: File, xml: XmlPullParser, now: Long,
    space: Long = folder.usableSpace, known: GuideTag? = null, tag: (GuideTag) -> Unit = {}): List<Station> {
    folder.mkdirs()
    folder.listFiles()?.forEach { if (now - it.lastModified() > HALF * 2) it.delete() }
    val file = File.createTempFile("guide", ".part", folder)
    try {
        return download(url, DOWNLOAD_LIMIT, agent, saved = true, known = known, tag = tag) { input, base ->
            val room = space - SPARE_SPACE
            var size = 0L
            var complete = false
            file.outputStream().use { out ->
                val buffer = ByteArray(1 shl 16)
                while (size < room) {
                    val n = input.read(buffer)
                    if (n < 0) { complete = true; break }
                    out.write(buffer, 0, n)
                    size += n
                }
            }
            file.inputStream().use { start ->
                val whole = BufferedInputStream(if (complete) start else SequenceInputStream(start, input), 1 shl 16)
                val text = if (whole.isGzip()) GZIPInputStream(whole, 1 shl 16) else whole
                guide(Limited(text, UNPACKED_LIMIT, gentle = true), xml, now, base)
            }
        }
    } finally { file.delete() }
}

/**
 * Some providers only answer players they know. When one refuses Eclipse's own name, ask again as a
 * browser and as VLC, and keep using the name that worked for that server. A name the viewer or the
 * playlist chose is never replaced.
 */
internal object AgentFallback : Interceptor {
    private const val PAUSE = 10 * 60_000L
    private val others = listOf(
        "Mozilla/5.0 (Linux; Android 12; Android TV) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/120.0 Safari/537.36",
        "VLC/3.0.20 LibVLC/3.0.20")
    private val refusals = setOf(401, 403, 406, 451, 884)
    private val accepted = ConcurrentHashMap<String, String>()
    private val refused = ConcurrentHashMap<String, Long>()

    override fun intercept(chain: Interceptor.Chain): Response {
        val request = chain.request()
        if (request.header("User-Agent") != DEFAULT_AGENT) return chain.proceed(request)
        val server = request.url.host + ":" + request.url.port
        fun ask(agent: String) = chain.proceed(request.newBuilder().header("User-Agent", agent).build())
        val known = accepted[server]
        var response = ask(known ?: DEFAULT_AGENT)
        if (response.code !in refusals) return response
        val now = System.nanoTime() / 1_000_000
        if (refused[server]?.let { now - it < PAUSE } == true) return response
        for (agent in listOf(DEFAULT_AGENT) + others) {
            if (agent == (known ?: DEFAULT_AGENT)) continue
            response.close()
            response = ask(agent)
            if (response.isSuccessful) {
                if (accepted.size > 200) accepted.clear()
                accepted[server] = agent
                return response
            }
        }
        if (refused.size > 200) refused.clear()
        refused[server] = now
        return response
    }
    internal fun forget() { accepted.clear(); refused.clear() }
}

/** Remembers which version of each guide is loaded. The keys are digests, never addresses. */
internal class GuideTags(private val prefs: android.content.SharedPreferences) {
    // Only two days of a guide are kept, so an unchanged one is still read again twice a day.
    private val session = HashMap<String, String>()
    fun find(id: String, now: Long): GuideTag? {
        val (time, kind, value) = (session[id] ?: prefs.getString(id, null))?.split('|', limit = 3)?.takeIf { it.size == 3 } ?: return null
        if (now - (time.toLongOrNull() ?: return null) !in 0 until DAY / 2) return null
        return GuideTag(value, kind == "d")
    }
    /** [stored] is false when the listings couldn't be saved: after a restart the older ones would come back. */
    fun keep(id: String, tag: GuideTag?, now: Long, stored: Boolean = true) {
        val entry = tag?.let { "$now|${if (it.dated) "d" else "e"}|${it.value}" }
        if (entry == null) session.remove(id) else session[id] = entry
        val edit = prefs.edit()
        if (prefs.all.size > 40) edit.clear()
        if (entry == null || !stored) edit.remove(id) else edit.putString(id, entry)
        edit.apply()
    }
}
