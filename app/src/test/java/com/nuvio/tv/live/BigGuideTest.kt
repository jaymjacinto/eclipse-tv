package com.nuvio.tv.live

import org.junit.After
import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Test
import org.kxml2.io.KXmlParser
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.OutputStream
import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket
import java.nio.file.Files
import kotlin.concurrent.thread
import java.util.zip.GZIPOutputStream

/** Guides like the ones EPGenius serves: hundreds of megabytes once unpacked, and not always tidy. */
class BigGuideTest {
    private val now = GuideTimes().read("20261230120000 +0000")!!
    private val folder = Files.createTempDirectory("guide").toFile()
    private val asked = java.util.Collections.synchronizedList(ArrayList<String>())
    private val server = ServerSocket(0, 20, InetAddress.getByName("127.0.0.1"))
    private var answer: (Exchange) -> Unit = {}
    private val url get() = "http://127.0.0.1:${server.localPort}/epg.xml.gz"

    private class Exchange(socket: Socket) {
        private val lines = socket.getInputStream().bufferedReader().lineSequence().takeWhile { it.isNotEmpty() }.toList()
        fun header(name: String) = lines.find { it.startsWith("$name:", true) }?.substringAfter(':')?.trim()
        val agent = header("User-Agent")!!
        val body: OutputStream = socket.getOutputStream()
        fun head(code: Int, length: Long, more: String = "") =
            body.write("HTTP/1.1 $code Answer\r\nContent-Length: $length\r\nConnection: close$more\r\n\r\n".toByteArray())
    }
    @Before fun start() {
        AgentFallback.forget()
        thread(isDaemon = true) {
            while (!server.isClosed) runCatching {
                server.accept().use { socket -> Exchange(socket).let { asked.add(it.agent); answer(it); it.body.flush() } }
            }
        }
    }
    @After fun stop() { server.close(); folder.deleteRecursively() }

    private fun send(body: ByteArray): (Exchange) -> Unit = { it.head(200, body.size.toLong()); it.body.write(body) }
    private fun gzip(write: (OutputStream) -> Unit) =
        ByteArrayOutputStream().also { GZIPOutputStream(it).use(write) }.toByteArray()
    private fun show(id: String, title: String) = """<programme channel="$id" start="20261230113000 +0000" stop="20261230123000 +0000"><title>$title</title></programme>"""
    private fun load(space: Long = Long.MAX_VALUE) = loadGuide(url, "", folder, KXmlParser(), now, space)

    @Test fun readsAGuideOverTheOldLimit() {
        val filler = ("""<programme channel="old" start="20261201113000 +0000" stop="20261201123000 +0000"><title>Past</title><desc>""" +
            "x".repeat(7800) + "</desc></programme>\n").toByteArray()
        val count = (340 shl 20) / filler.size
        answer = send(gzip { out ->
            out.write("""<tv><channel id="a"><display-name>News</display-name></channel>${show("a","First")}""".toByteArray())
            repeat(count) { out.write(filler) }
            out.write((show("b", "Last") + "</tv>").toByteArray())
        })
        assertEquals(setOf("First", "Last"), load().flatMap { it.shows }.map { it.title }.toSet())
        assertTrue(folder.listFiles()!!.isEmpty())
        // Not enough storage to keep it first: read it from the connection.
        assertEquals(setOf("First", "Last"), load(201L shl 20).flatMap { it.shows }.map { it.title }.toSet())
    }
    @Test fun keepsWhatItReadBeforeABreak() {
        answer = send("<tv>${show("a","Tom & Jerry")}${show("b","<b>Bold</b> news")}<programme channel=".toByteArray())
        val stations = load().associate { it.id to it.shows.single().title }
        assertEquals("Tom & Jerry", stations["a"])
        assertEquals("Bold news", stations["b"])
    }
    @Test fun aGzipThatStopsEarlyKeepsItsStart() {
        val random = java.util.Random(1)
        val whole = gzip { out ->
            out.write("<tv>".toByteArray())
            repeat(20000) { out.write(show("c$it", "Show ${random.nextLong()}").toByteArray()) }
            out.write("</tv>".toByteArray())
        }
        answer = send(whole.copyOf(whole.size / 2))
        assertTrue(load().size in 5000..19000)
    }
    @Test fun aWebPageIsNamedAsOne() {
        answer = send("<!doctype html><html lang=en><head><meta charset=utf-8></head></html>".toByteArray())
        val e = runCatching { load() }.exceptionOrNull()
        assertEquals("The guide link opened a web page", (e as SourceProblem).note)
    }
    @Test fun aDroppedConnectionIsAFailureNotAShortGuide() {
        answer = { it.head(200, 5000); it.body.write("<tv>${show("a","One")}".toByteArray()); it.body.flush() }
        assertTrue(runCatching { load() }.exceptionOrNull() is java.io.IOException)
    }
    @Test fun asksAgainUnderAnotherNameAndRemembersIt() {
        val body = "<tv>${show("a","One")}</tv>".toByteArray()
        answer = { if (it.agent.startsWith("VLC")) send(body)(it) else it.head(403, 0) }
        assertEquals(1, load().size)
        assertEquals(3, asked.size)
        load()
        assertEquals(4, asked.size)
        // A name the viewer chose stays as it is.
        assertEquals(403, (runCatching { loadGuide(url, "Mine", folder, KXmlParser(), now) }.exceptionOrNull() as HttpFailure).code)
        assertEquals("Mine", asked.last())
    }
    @Test fun aRealRefusalIsNotRepeatedEachTime() {
        answer = { it.head(403, 0) }
        repeat(3) { assertEquals(403, (runCatching { load() }.exceptionOrNull() as HttpFailure).code) }
        assertEquals(5, asked.size)
    }
    @Test fun anUnchangedGuideIsNotSentAgain() {
        val body = "<tv>${show("a","One")}</tv>".toByteArray()
        answer = {
            if (it.header("If-None-Match") == "\"v1\"") it.head(304, 0)
            else { it.head(200, body.size.toLong(), "\r\nETag: \"v1\""); it.body.write(body) }
        }
        var tag: GuideTag? = null
        loadGuide(url, "", folder, KXmlParser(), now, tag = { tag = it })
        assertEquals(GuideTag("\"v1\"", false), tag)
        assertEquals(304, (runCatching { loadGuide(url, "", folder, KXmlParser(), now, known = tag) }.exceptionOrNull() as HttpFailure).code)
    }
    private fun read(text: String, trim: Boolean) = guide(text.byteInputStream(), KXmlParser(), now, "https://example.org/", trim = trim)
    @Test fun leavingOutOldShowsChangesNothing() {
        val zones = listOf(" +0000", " -0800", " +0530", "", " UTC", " +01:00", "Z", " +2400", " junk")
        val random = java.util.Random(7)
        val format = java.text.SimpleDateFormat("yyyyMMddHHmmss").apply { timeZone = java.util.TimeZone.getTimeZone("UTC") }
        fun stamp(t: Long) = format.format(t).let { if (random.nextInt(20) == 0) it.dropLast(2) else it } + zones[random.nextInt(zones.size)]
        val text = buildString {
            append("<?xml version='1.0'?><tv><channel id='c0'><display-name>Zero</display-name></channel>")
            repeat(30000) {
                // Around both edges of the window most of all.
                val near = listOf(now - 2*HALF, now + 2*DAY, now)[random.nextInt(3)]
                val start = near + (random.nextInt(48) - 24) * HALF / 2
                val stop = start + random.nextInt(8) * HALF / 2
                val q = if (random.nextBoolean()) '"' else '\''
                val times = listOf("start=$q${stamp(start)}$q", "stop=$q${stamp(stop)}$q").filter { random.nextInt(50) > 0 }.shuffled(random)
                val tag = "<programme${if (random.nextInt(9) == 0) "\n " else " "}${times.joinToString(" ")} channel=\"c${it % 4000}\""
                if (random.nextInt(40) == 0) append("$tag/>")
                else append("$tag clumpidx=\"0/1\"><title>Show $it</title><desc>${"é<b>x</b>".repeat(random.nextInt(9))}</desc></programme>\n")
            }
            append("<programme start=\"20270231000000 +0000\" stop=\"20270232000000 +0000\" channel=\"c1\"><title>No such day</title></programme></tv>")
        }
        val plain = read(text, false)
        assertTrue(plain.sumOf { it.shows.size } > 3000)
        assertEquals(plain, read(text, true))
        // Nothing current is touched, down to the last byte, wherever the input ends.
        val kept = "<tv>${show("a","One")}${show("b","Two")}</tv>"
        for (n in 0..kept.length) assertEquals(kept.take(n), String(CurrentShows(kept.take(n).byteInputStream(), now).readBytes()))
        // Any split of the input gives the same bytes.
        class Drip(val from: java.io.InputStream) : java.io.InputStream() {
            override fun read() = from.read()
            override fun read(b: ByteArray, off: Int, len: Int) = from.read(b, off, minOf(len, 1 + random.nextInt(90)))
        }
        val whole = CurrentShows(text.byteInputStream(), now).readBytes()
        assertTrue(whole.size < text.toByteArray().size)
        assertArrayEquals(whole, CurrentShows(Drip(text.byteInputStream()), now).readBytes())
    }
    /** Real files: put them in the folder named by ECLIPSE_GUIDES. */
    @Test fun realGuides() {
        val files = System.getenv("ECLIPSE_GUIDES")?.let { File(it).listFiles() }.orEmpty().sorted()
        assumeTrue(files.isNotEmpty())
        for (file in files) {
            answer = { it.head(200, file.length()); file.inputStream().use { f -> f.copyTo(it.body) } }
            System.gc()
            val started = System.nanoTime()
            val result = runCatching { loadGuide(url, "", folder, KXmlParser(), System.currentTimeMillis()) }
            if (System.getenv("ECLIPSE_COMPARE") != null && result.isSuccess) {
                val at = System.currentTimeMillis()
                fun whole(trim: Boolean): Pair<List<Station>, Long> {
                    val t = System.nanoTime()
                    return java.util.zip.GZIPInputStream(file.inputStream(), 1 shl 16).use { guide(it, KXmlParser(), at, url, trim = trim) } to (System.nanoTime() - t) / 1_000_000
                }
                val before = whole(false); val after = whole(true)
                assertEquals(before.first, after.first)
                val streams = after.first.mapIndexed { n, it -> Stream(it.name + " HD", "G${n % 50}", "", if (n % 3 == 0) "" else it.id, null, "https://example.org/$n.ts") }
                repeat(2) {
                    val t0 = System.nanoTime(); val rows = channels(streams, after.first, emptyMap(), true)
                    val t1 = System.nanoTime(); attachListings(rows, after.first, emptyMap())
                    val t2 = System.nanoTime(); PosterGuide(after.first)
                    val t3 = System.nanoTime(); val size = ByteArrayOutputStream().also { java.io.DataOutputStream(it).writeStationGuide(after.first) }.size()
                    val t4 = System.nanoTime()
                    println("STEP ${file.name} channels ${(t1-t0)/1_000_000} attach ${(t2-t1)/1_000_000} posters ${(t3-t2)/1_000_000} save ${(t4-t3)/1_000_000} ms, ${size shr 20} MB")
                }
                println("GUIDE ${file.name} same listings, ${before.second} ms before, ${after.second} ms after")
            }
            println("GUIDE ${file.name} total ${(System.nanoTime()-started)/1_000_000} ms " +
                result.fold({ "stations=${it.size} shows=${it.sumOf { s -> s.shows.size }}" }, { "$it" }))
        }
    }
}
