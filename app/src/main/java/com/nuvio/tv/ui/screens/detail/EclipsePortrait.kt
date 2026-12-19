package com.nuvio.tv.ui.screens.detail

import java.net.URL
import java.net.URLEncoder
import javax.net.ssl.HttpsURLConnection
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import org.json.JSONObject

/** Optional lookup for name-only credits. Never include the title or profile in requests. */
internal object EclipsePortrait {
    private val gate = Semaphore(2)
    private val cache = object : LinkedHashMap<String, String>(128, .75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, String>?) = size > 128
    }

    suspend fun find(name: String, crew: Boolean): String? = withContext(Dispatchers.IO) {
        if (name.length !in 2..90 || !name.matches(Regex("[\\p{L}\\p{M} .’'·-]+"))) return@withContext null
        val key = "$name/$crew"
        gate.withPermit {
            synchronized(cache) { cache[key] }?.let { return@withPermit it }
            val suffix = if (crew) " (filmmaker)" else " (actor)"
            for (title in listOf(name, name + suffix)) {
                val result = try { lookup(title, crew) }
                    catch (_: java.io.IOException) { break }
                    catch (_: org.json.JSONException) { null }
                if (result != null) {
                    synchronized(cache) { cache[key] = result }
                    return@withPermit result
                }
            }
            null
        }
    }

    private fun lookup(title: String, crew: Boolean): String? {
        val slug = URLEncoder.encode(title.replace(' ', '_'), "UTF-8").replace("%28","(").replace("%29",")")
        val connection = URL("https://en.wikipedia.org/api/rest_v1/page/summary/$slug").openConnection() as HttpsURLConnection
        return try {
            connection.connectTimeout = 6500
            connection.readTimeout = 7000
            connection.instanceFollowRedirects = false
            connection.setRequestProperty("User-Agent", "EclipseTV/1.1.1 (Android TV portrait lookup)")
            if (connection.responseCode != 200) return null
            val page = JSONObject(connection.inputStream.bufferedReader().use { it.readText() })
            if (page.optString("type") != "standard" || !page.optString("title").equals(title, true)) return null
            val role = if (crew) "director|filmmaker|screenwriter|writer|producer" else "actor|actress|comedian"
            if (!Regex("\\b($role)\\b", RegexOption.IGNORE_CASE).containsMatchIn(page.optString("description"))) return null
            page.optJSONObject("thumbnail")?.optString("source")?.takeIf {
                it.startsWith("https://upload.wikimedia.org/") || it.startsWith("https://thumb.wikimedia.org/")
            }
        } finally { connection.disconnect() }
    }
}
