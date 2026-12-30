package com.nuvio.tv.core.network

import java.io.IOException
import okhttp3.OkHttpClient
import okhttp3.ResponseBody

/**
 * Plugins are code that runs in the app, so they only come over an encrypted connection, except
 * from a server at home. A plain address is tried as https, and a redirect to plain is refused.
 */
fun OkHttpClient.Builder.onlySecureCode(): OkHttpClient.Builder = this
    .addInterceptor { chain ->
        val request = chain.request()
        val url = request.url
        if (url.isHttps || isHomeHost(url.host)) return@addInterceptor chain.proceed(request)
        val secure = url.newBuilder().scheme("https").apply { if (url.port == 80) port(443) }.build()
        chain.proceed(request.newBuilder().url(secure).build())
    }
    .addNetworkInterceptor { chain ->
        val url = chain.request().url
        if (!url.isHttps && !isHomeHost(url.host)) throw IOException("Plugins need an https address")
        chain.proceed(chain.request())
    }

internal fun isHomeHost(host: String): Boolean {
    val name = host.lowercase()
    if (':' in name) {
        return name == "::1" || name.startsWith("fc") || name.startsWith("fd") || name.startsWith("fe80:")
    }
    val parts = name.split('.').map { it.toIntOrNull() }
    if (parts.size == 4 && null !in parts) {
        val (first, second) = parts.map { it!! }
        return first == 10 || first == 127 || first == 192 && second == 168 || first == 172 && second in 16..31 ||
            first == 169 && second == 254 || first == 100 && second in 64..127
    }
    return '.' !in name || HOME_ENDINGS.any(name::endsWith)
}

private val HOME_ENDINGS = listOf(".local", ".lan", ".home", ".internal", ".home.arpa", ".localhost")

/** Reads the whole body, but never more than [limit] bytes of it. */
fun ResponseBody.bytesUpTo(limit: Long): ByteArray {
    if (source().request(limit + 1)) throw IOException("Download is too large")
    return source().readByteArray()
}

fun ResponseBody.stringUpTo(limit: Long): String =
    bytesUpTo(limit).toString(contentType()?.charset() ?: Charsets.UTF_8)
