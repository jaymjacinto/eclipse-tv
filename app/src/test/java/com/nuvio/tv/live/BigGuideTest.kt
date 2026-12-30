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
        val agent = socket.getInputStream().bufferedReader().lineSequence().takeWhile { it.isNotEmpty() }.toList()
            .first { it.startsWith("User-Agent:", true) }.substringAfter(':').trim()
        val body: OutputStream = socket.getOutputStream()
        fun head(code: Int, length: Long) =
            body.write("HTTP/1.1 $code Answer\r\nContent-Length: $length\r\nConnection: close\r\n\r\n".toByteArray())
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
    /** Real files: put them in the folder named by ECLIPSE_GUIDES. */
    @Test fun realGuides() {
        val files = System.getenv("ECLIPSE_GUIDES")?.let { File(it).listFiles() }.orEmpty().sorted()
        assumeTrue(files.isNotEmpty())
        for (file in files) {
            answer = { it.head(200, file.length()); file.inputStream().use { f -> f.copyTo(it.body) } }
            System.gc()
            val started = System.nanoTime()
            val result = runCatching { loadGuide(url, "", folder, KXmlParser(), System.currentTimeMillis()) }
            println("GUIDE ${file.name} ${(System.nanoTime()-started)/1_000_000} ms " +
                result.fold({ "stations=${it.size} shows=${it.sumOf { s -> s.shows.size }}" }, { "$it" }))
        }
    }
}
