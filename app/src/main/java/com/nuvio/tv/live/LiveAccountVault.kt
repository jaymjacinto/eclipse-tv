package com.nuvio.tv.live

import com.nuvio.tv.BuildConfig
import kotlinx.coroutines.*
import kotlinx.serialization.json.*
import java.net.URL
import javax.net.ssl.HttpsURLConnection

// Only the fixed Eclipse origin may receive an official session. Probe without
// credentials so a metadata-only deployment can still use the TV exchange.
internal object LiveAccountVault {
    private const val ORIGIN="https://eclipse-tmdb.jaymjmedia.workers.dev"
    val configured get() = BuildConfig.ECLIPSE_WORKER.trimEnd('/') == ORIGIN

    suspend fun exchange(account:String,token:String,action:String,value:String):String? = withContext(Dispatchers.IO) {
        if (!configured)return@withContext null
        require(action=="wrap" || action=="unwrap")
        val wrap=action=="wrap"
        require(value.matches(Regex(if(wrap)"[0-9a-f]{32}" else "[0-9a-f]{88}")))
        fun call(body:ByteArray?):String? {
            val c=URL("$ORIGIN/eclipse/live/v1").openConnection() as HttpsURLConnection
            try {
                c.instanceFollowRedirects=false
                c.useCaches=false
                c.connectTimeout=8000
                c.readTimeout=10000
                c.setRequestProperty("Cache-Control","no-store")
                if(body!=null){
                    c.requestMethod="POST"
                    c.doOutput=true
                    c.setFixedLengthStreamingMode(body.size)
                    c.setRequestProperty("Authorization","Bearer $token")
                    c.setRequestProperty("apikey",BuildConfig.SUPABASE_ANON_KEY)
                    c.setRequestProperty("Content-Type","application/json")
                    c.outputStream.use { it.write(body) }
                }
                if(c.responseCode!=200)return null
                return c.inputStream.bufferedReader().use { reader ->
                    buildString {
                        while(length<100){
                            val ch=reader.read()
                            if(ch<0)break
                            append(ch.toChar())
                        }
                    }
                }
            } finally { c.disconnect() }
        }
        try {
            if(call(null)!="eclipse-source-v1")return@withContext null
            ensureActive()
            val body=buildJsonObject { put("account",account);put(action,value) }
            call(body.toString().encodeToByteArray())?.takeIf {
                it.matches(Regex(if(wrap)"[0-9a-f]{88}" else "[0-9a-f]{32}"))
            }
        } catch(e:CancellationException){throw e}
          catch(_:java.io.IOException){null}
    }
}
