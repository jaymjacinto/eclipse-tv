package com.nuvio.tv.live

import com.nuvio.tv.data.remote.supabase.SupabaseProfileSettingsBlob
import java.io.ByteArrayOutputStream
import java.net.URL
import java.net.URLStreamHandler
import java.security.Security
import javax.net.ssl.HttpsURLConnection
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.*
import org.conscrypt.Conscrypt

// Standalone JVM only. Route the real client's requests to the repository Worker
// over a pipe. The test process never opens a socket or uses a viewer account.
private class Pipe(val node:Process): URLStreamHandler() {
    val input=node.inputStream.bufferedReader()
    val output=node.outputStream.bufferedWriter()
    var probes=0
    var posts=0

    override fun openConnection(target:URL): HttpsURLConnection {
        check(target.toString()=="https://eclipse-tmdb.jaymjmedia.workers.dev/eclipse/live/v1")
        return object:HttpsURLConnection(target) {
            private val bytes=ByteArrayOutputStream()
            override fun getOutputStream()=bytes
            override fun usingProxy()=false
            override fun connect()=Unit
            override fun disconnect()=Unit
            override fun getCipherSuite()="test"
            override fun getLocalCertificates():Array<java.security.cert.Certificate>?=null
            override fun getServerCertificates()=emptyArray<java.security.cert.Certificate>()
            private val reply by lazy {
                check(!instanceFollowRedirects && !useCaches)
                val request=buildJsonObject {
                    put("method",requestMethod)
                    put("url",target.toString())
                    put("headers",buildJsonObject {
                        requestProperties.forEach { (key,values)-> put(key,values.single()) }
                    })
                    if(requestMethod=="POST"){
                        posts++
                        check(bytes.size()==fixedContentLength)
                        check("invalid" !in bytes.toString("UTF-8"))
                        put("body",bytes.toString("UTF-8"))
                    } else {
                        probes++
                        check(getRequestProperty("Authorization")==null && bytes.size()==0)
                    }
                }
                output.write(request.toString())
                output.newLine()
                output.flush()
                Json.parseToJsonElement(input.readLine()).jsonObject
            }
            override fun getResponseCode()=reply.getValue("status").jsonPrimitive.int
            override fun getInputStream()=reply.getValue("value").jsonPrimitive.content.byteInputStream()
        }
    }
}

fun main(args:Array<String>) {
    val node=ProcessBuilder("node",args.single()).redirectError(ProcessBuilder.Redirect.INHERIT).start()
    try {
        val pipe=Pipe(node)
        URL.setURLStreamHandlerFactory { protocol -> if(protocol=="https")pipe else null }
        val account="11111111-2222-3333-4444-555555555555"
        val sources=listOf(Source("TV","https://host.invalid","test","demo"),
            Source("Guide","https://guide.invalid/list.xml",onlyGuide=true))
        val vault:suspend (String,String)->String?={action,value->
            LiveAccountVault.exchange(account,"synthetic-test-session",action,value)
        }
        fun device():java.security.KeyPair=error("Pairing should never be needed")
        runBlocking {
            val book=SourceBook(sources,code=AccountSources.generate())
            val prepared=SignInSources.prepare(account,book,null,vault,device=::device)
            val doc=checkNotNull(prepared.update)
            val record=SupabaseProfileSettingsBlob(1,JsonObject(doc.entries.reversed().associate { it.toPair() }),"revision")
            val transport=Json.encodeToString(listOf(record))
            check(!transport.contains("invalid") && !transport.contains(book.code))
            val response=Json.decodeFromString<List<SupabaseProfileSettingsBlob>>(transport).single()
            Security.insertProviderAt(Conscrypt.newProvider(),1)
            check(javax.crypto.Cipher.getInstance("AES/GCM/NoPadding").provider.name=="Conscrypt")
            val fresh=SourceBook(emptyList())
            val recovered=SignInSources.prepare(account,fresh,response.settingsJson,vault,device=::device)
            val restored=checkNotNull(recovered.step.next)
            check(restored.local==sources && recovered.recoverable && recovered.update==null)
            val edit=restored.copy(local=sources.take(1))
            val updated=SignInSources.prepare(account,edit,response.settingsJson,vault,device=::device)
            Security.removeProvider("Conscrypt")
            val reread=SignInSources.prepare(account,fresh,checkNotNull(updated.update),vault,device=::device)
            check(reread.step.next?.local==edit.local)
            check(pipe.posts==4 && pipe.probes==4)
        }
        println("Passed client / Worker / JSON / Conscrypt restore and reverse edit with simulated identity and transport.")
    } finally {
        node.outputStream.close()
        node.destroy()
    }
}
