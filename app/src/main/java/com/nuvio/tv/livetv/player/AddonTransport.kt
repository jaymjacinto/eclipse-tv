package com.nuvio.tv.livetv.player

import com.nuvio.tv.core.network.IPv4FirstDns
import com.nuvio.tv.core.network.PlaybackSocketFactory
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.OkHttpClient
import okhttp3.Protocol
import java.util.concurrent.TimeUnit

// OkHttp includes the DNS and socket factory instances in its connection identity.
// Share only transport configuration. Per-stream headers stay on their own requests.
private val addonDns = IPv4FirstDns()
private val mediaHeaders = setOf("host", "connection", "user-agent", "accept", "accept-encoding",
    "accept-language", "range", "if-range", "if-none-match", "if-modified-since", "cache-control")

// Use the Discover redirect policy only for resolved TV add-on streams.
// Bound credentials to the original origin, including later HLS segment requests.
internal fun addonTransport(base: OkHttpClient, stream: String? = null): OkHttpClient {
    val origin = stream?.toHttpUrlOrNull()
    return base.newBuilder()
        .dns(addonDns)
        .socketFactory(PlaybackSocketFactory)
        .protocols(listOf(Protocol.HTTP_1_1))
        .connectTimeout(8, TimeUnit.SECONDS)
        .readTimeout(15, TimeUnit.SECONDS)
        .followRedirects(true)
        .followSslRedirects(true)
        .addNetworkInterceptor { chain ->
            val source = origin ?: chain.call().request().url
            val request = chain.request()
            val target = request.url
            if (source.scheme == target.scheme && source.host == target.host && source.port == target.port) {
                chain.proceed(request)
            } else {
                val clean = request.newBuilder()
                for (key in request.headers.names()) {
                    if (key.lowercase() in mediaHeaders) continue
                    if (key.equals("Origin", true) || key.equals("Referer", true)) {
                        val hint = request.header(key)?.toHttpUrlOrNull()
                        if (hint != null && hint.username.isEmpty() && hint.password.isEmpty() &&
                            hint.query == null && hint.fragment == null && hint.encodedPath == "/") continue
                    }
                    clean.removeHeader(key)
                }
                chain.proceed(clean.build())
            }
        }.build()
}
