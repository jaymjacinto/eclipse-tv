package com.nuvio.tv.core.tmdb

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import java.security.KeyStore
import java.util.concurrent.TimeUnit
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec
import okhttp3.OkHttpClient
import okhttp3.Request

internal object EclipseAccess {
    private const val alias = "eclipse_tmdb_v1"
    private fun prefs(c: Context) = c.getSharedPreferences(alias, Context.MODE_PRIVATE)
    private fun key(): SecretKey {
        val store = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        (store.getKey(alias, null) as? SecretKey)?.let { return it }
        return KeyGenerator.getInstance("AES", "AndroidKeyStore").apply {
            init(KeyGenParameterSpec.Builder(alias,
                KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE).build())
        }.generateKey()
    }
    @Volatile private var cached: String? = null
    @Synchronized fun save(c: Context, value: String): Boolean {
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, key())
        val data = cipher.iv + cipher.doFinal(value.toByteArray())
        val ok = prefs(c).edit().putString("data", Base64.encodeToString(data, Base64.NO_WRAP)).commit()
        if (ok) cached = value
        return ok
    }
    fun configured(c: Context) = prefs(c).contains("data")
    @Synchronized fun clear(c: Context) {
        cached = null
        prefs(c).edit().clear().apply()
    }
    @Synchronized private fun read(c: Context): String? {
        cached?.let { return it }
        val data = prefs(c).getString("data", null) ?: return null
        return runCatching {
            val bytes = Base64.decode(data, Base64.NO_WRAP)
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.DECRYPT_MODE, key(), GCMParameterSpec(128, bytes, 0, 12))
            String(cipher.doFinal(bytes,12,bytes.size-12), Charsets.UTF_8).also { cached = it }
        }.getOrNull()
    }

    private val plain = OkHttpClient.Builder().followRedirects(false).followSslRedirects(false)
        .callTimeout(15, TimeUnit.SECONDS).build()
    private val apiKey = Regex("[a-fA-F0-9]{32}")
    private val token = Regex("[A-Za-z0-9_-]+\\.[A-Za-z0-9_-]+\\.[A-Za-z0-9_-]+")
    private fun attach(request: Request, value: String): Request {
        val url = request.url
        require(url.isHttps && url.host == "api.themoviedb.org" && url.port == 443)
        val builder = request.newBuilder()
        val endpoint = url.newBuilder().removeAllQueryParameters("api_key")
        if (apiKey.matches(value)) endpoint.addQueryParameter("api_key", value)
        else builder.header("Authorization", "Bearer $value")
        return builder.url(endpoint.build()).build()
    }
    // Add the credential only on the wire, outside application logging and sync.
    fun client(c: Context): OkHttpClient {
        val origin = com.nuvio.tv.BuildConfig.ECLIPSE_WORKER
        if (origin.isNotEmpty()) return plain.newBuilder().addInterceptor { chain ->
            val src = chain.request()
            val dest = src.url
            if (src.method != "GET" || dest.host != "api.themoviedb.org" || !dest.isHttps ||
                dest.port != 443 || !dest.encodedPath.startsWith("/3/")) {
                throw java.io.IOException("Unexpected metadata request")
            }
            val path = dest.newBuilder().removeAllQueryParameters("api_key").build()
            val query = path.encodedQuery?.let { "?$it" }.orEmpty()
            val request = Request.Builder().url(origin + path.encodedPath + query)
                .header("Accept", "application/json").build()
            chain.proceed(request)
        }.build()
        return plain.newBuilder().addNetworkInterceptor { chain ->
        val original = chain.request()
        val value = read(c)
        if (value == null || original.url.host != "api.themoviedb.org" ||
            !original.url.isHttps || original.url.port != 443) chain.proceed(original)
        else chain.proceed(attach(original, value)).newBuilder().request(original).build()
    }.build()
    }

    fun check(value: String): String? {
        if (!apiKey.matches(value) && !token.matches(value)) return "Enter a TMDB API key or API Read Access Token."
        val request = Request.Builder().url("https://api.themoviedb.org/3/configuration").build()
        return try {
            plain.newCall(attach(request, value)).execute().use {
                when {
                    it.code == 401 || it.code == 403 -> "TMDB rejected this key. Check it and retry."
                    it.isSuccessful && org.json.JSONObject(it.body?.string().orEmpty()).has("images") -> null
                    else -> "TMDB is unavailable. Try again later."
                }
            }
        } catch (_: Exception) { "Could not reach TMDB. Check your connection." }
    }
}
