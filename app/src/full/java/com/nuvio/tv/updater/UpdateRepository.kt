package com.nuvio.tv.updater

import android.content.Context
import com.nuvio.tv.updater.model.AppUpdate
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.util.concurrent.TimeUnit

internal class NoEligibleUpdateException(channel: UpdateChannel) :
    IllegalStateException("No release on ${channel.storedValue}")

@Singleton
class UpdateRepository @Inject constructor(@ApplicationContext private val context: Context) {
    private val client by lazy {
        OkHttpClient.Builder().followRedirects(false).callTimeout(12, TimeUnit.SECONDS).build()
    }

    suspend fun getLatestUpdate(channel: UpdateChannel): Result<AppUpdate> = withContext(Dispatchers.IO) {
        runCatching {
            val origin = EclipseFeed.read(context)
            require(origin.isNotEmpty() && origin == EclipseFeed.normalize(origin)) {
                "Set the Eclipse update address in Settings → About first."
            }
            val url = "$origin/eclipse-${channel.storedValue}.json"
            val request = Request.Builder().url(url).header("Cache-Control", "no-cache").build()
            val data = client.newCall(request).execute().use { response ->
                check(response.code == 200) { "Update feed unavailable (HTTP ${response.code})" }
                val source = requireNotNull(response.body).source()
                check(!source.request(65537)) { "Update file is too large" }
                JSONObject(source.readUtf8())
            }
            if (!data.has("version") && data.optBoolean("empty")) throw NoEligibleUpdateException(channel)
            require(data.optString("applicationId") == context.packageName) { "Wrong Eclipse app" }
            val version = data.getString("version")
            val code = data.getLong("versionCode")
            val size = data.getLong("bytes")
            val hash = data.getString("sha256")
            require(validRelease(version, code, size, hash, channel)) { "Invalid Eclipse release" }
            AppUpdate(version, "Eclipse $version", data.optString("notes").take(4000),
                null, "Eclipse-$code-$hash.apk", "$origin/Eclipse-$code.apk", size, hash, code,
                important = data.optBoolean("important", false))
        }.onFailure { if (it is kotlinx.coroutines.CancellationException) throw it }
    }
}
