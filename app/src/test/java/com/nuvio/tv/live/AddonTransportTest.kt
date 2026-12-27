package com.nuvio.tv.live

import com.nuvio.tv.livetv.player.addonTransport
import okhttp3.mockwebserver.*
import okhttp3.OkHttpClient
import okhttp3.Request
import org.junit.Assert.*
import org.junit.Test
import java.io.File
import java.net.InetAddress
import java.security.KeyStore
import java.util.concurrent.atomic.AtomicReference
import javax.net.ssl.*

class AddonTransportTest {
    @Test fun pooledConnectionsCanBeReusedAcrossChannelChanges() {
        val server=MockWebServer()
        server.start(InetAddress.getByName("127.0.0.1"),0)
        val base=OkHttpClient()
        try {
            for (i in 0..1) {
                server.enqueue(MockResponse().setBody("segment"))
                val url=server.url("/channel/$i").toString()
                val client=addonTransport(base,url)
                val req=Request.Builder().url(url).header("Authorization","Bearer test$i").build()
                client.newCall(req).execute().use { assertEquals("segment",it.body.string()) }
                val received=server.takeRequest()
                assertEquals(i,received.sequenceNumber)
                assertEquals("Bearer test$i",received.getHeader("Authorization"))
            }
        } finally {
            base.connectionPool.evictAll()
            server.shutdown()
        }
    }

    @Test fun crossProtocolRedirectsPreserveMediaButIsolateCredentials() {
        // Real TLS on loopback. Trust only the ephemeral server certificate for this client.
        val dir=java.nio.file.Files.createTempDirectory("guide-test").toFile()
        val http=MockWebServer()
        val https=MockWebServer()
        try {
            val file=File(dir,"server.p12")
            val tool=File(System.getProperty("java.home"),"bin/keytool")
            val gen=ProcessBuilder(tool.path,"-genkeypair","-alias","test","-keystore",file.path,
                "-storetype","PKCS12","-storepass","test-only","-keyalg","RSA","-dname","CN=localhost",
                "-ext","SAN=ip:127.0.0.1,dns:localhost","-validity","1").redirectErrorStream(true).start()
            val output=gen.inputStream.bufferedReader().readText()
            assertEquals(output,0,gen.waitFor())
            val pass="test-only".toCharArray()
            val ks=KeyStore.getInstance("PKCS12").apply { file.inputStream().use { load(it,pass) } }
            val km=KeyManagerFactory.getInstance(KeyManagerFactory.getDefaultAlgorithm()).apply { init(ks,pass) }
            val tm=TrustManagerFactory.getInstance(TrustManagerFactory.getDefaultAlgorithm()).apply { init(ks) }
            val ctx=SSLContext.getInstance("TLS").apply { init(km.keyManagers,tm.trustManagers,null) }
            https.useHttps(ctx.socketFactory,false)
            val host=InetAddress.getByName("127.0.0.1")
            http.start(host,0)
            https.start(host,0)
            val clear="http://127.0.0.1:"+http.port
            val secure="https://127.0.0.1:"+https.port
            val last=AtomicReference<RecordedRequest>()
            val path=AtomicReference<String>()
            for((server,destination) in listOf(http to secure,https to clear)) {
                server.dispatcher=object:Dispatcher() {
                    override fun dispatch(request:RecordedRequest):MockResponse {
                        return when(request.path?.substringBefore('?')) {
                            "/go" -> MockResponse().setResponseCode(307)
                                .addHeader("Location",destination+"/playlist.m3u8?sig=a%2Fb%3D")
                            "/broken" -> MockResponse().setResponseCode(307)
                            "/loop" -> MockResponse().setResponseCode(307).addHeader("Location","/loop")
                            "/playlist.m3u8" -> {
                                last.set(request)
                                path.set(request.method+" "+request.path)
                                MockResponse().setBody("#EXTM3U\n")
                            }
                            else -> MockResponse().setResponseCode(404)
                        }
                    }
                }
            }
            val base=OkHttpClient.Builder().sslSocketFactory(ctx.socketFactory,tm.trustManagers.single() as X509TrustManager)
                .followSslRedirects(false).build()
            for(url in listOf(clear,secure)) {
                val request=Request.Builder().url(url+"/go").header("Range","bytes=0-")
                    .header("User-Agent","TV").header("Cookie","private=yes")
                    .header("Authorization","Bearer test").header("X-Api-Key","test").build()
                base.newCall(request).execute().use { assertEquals(307,it.code) }
                val client=addonTransport(base,url+"/go")
                client.newCall(request).execute().use {
                    assertEquals(200,it.code)
                    assertEquals("#EXTM3U\n",it.body.string())
                }
                assertEquals("GET /playlist.m3u8?sig=a%2Fb%3D",path.get())
                assertEquals("bytes=0-",last.get().getHeader("Range"))
                assertEquals("TV",last.get().getHeader("User-Agent"))
                for(name in listOf("Cookie","Authorization","X-Api-Key")) assertNull(last.get().getHeader(name))
                client.newCall(request.newBuilder().url(url+"/playlist.m3u8").build()).execute().close()
                assertEquals("Bearer test",last.get().getHeader("Authorization"))
                client.newCall(request.newBuilder().url(url+"/broken").build()).execute().use { assertEquals(307,it.code) }
                try {
                    client.newCall(request.newBuilder().url(url+"/loop").build()).execute().close()
                    fail("Expected redirect limit")
                } catch(expected:java.net.ProtocolException) { assertTrue(expected.message.orEmpty().contains("Too many")) }
            }
            assertFalse(base.followSslRedirects)
        } finally {
            http.shutdown();https.shutdown();dir.deleteRecursively()
        }
    }
}
