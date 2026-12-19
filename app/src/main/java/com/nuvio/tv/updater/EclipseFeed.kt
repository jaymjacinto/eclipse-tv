package com.nuvio.tv.updater

import android.content.Context
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull

object EclipseFeed {
    const val DEFAULT_ORIGIN = "https://pub-e74cbec53b424efd9c1980dfee28bf83.r2.dev"
    private fun prefs(context: Context) = context.getSharedPreferences("eclipse_updates", 0)
    fun read(context: Context) = prefs(context).getString("origin", DEFAULT_ORIGIN).orEmpty()
    fun save(context: Context, origin: String) = prefs(context).edit().putString("origin", origin).apply()

    fun normalize(input: String): String? {
        val host = input.trim().removePrefix("https://").removeSuffix("/")
        if (host.isEmpty()) return if (input.isBlank()) "" else null
        if (!host.matches(Regex("[a-zA-Z0-9.-]+")) || !host.contains('.')) return null
        val url = "https://$host/".toHttpUrlOrNull() ?: return null
        return "https://" + url.host
    }
}
