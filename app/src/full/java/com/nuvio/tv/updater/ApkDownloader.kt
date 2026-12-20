package com.nuvio.tv.updater

import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.currentCoroutineContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.io.FileOutputStream
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class ApkDownloader @Inject constructor(
    private val okHttpClient: OkHttpClient
) {

    suspend fun download(
        url: String,
        destinationFile: File,
        onProgress: (downloadedBytes: Long, totalBytes: Long?) -> Unit
    ): Result<File> {
        suspend fun attempt(): Result<File> = runCatching {
            currentCoroutineContext().ensureActive()
            destinationFile.parentFile?.mkdirs()
            if (destinationFile.exists()) destinationFile.delete()

            val request = Request.Builder()
                .url(url)
                .build()

            okHttpClient.newBuilder().followRedirects(false).build().newCall(request).execute().use { response ->
                if (!response.isSuccessful) {
                    error("Download failed: HTTP ${response.code}")
                }

                val body = response.body ?: error("Empty download body")
                val total = body.contentLength().takeIf { it > 0 }

                body.byteStream().use { input ->
                    FileOutputStream(destinationFile).use { output ->
                        val buffer = ByteArray(65536)
                        var reported = 0L
                        var downloaded = 0L
                        while (true) {
                            currentCoroutineContext().ensureActive()
                            val read = input.read(buffer)
                            if (read <= 0) break
                            output.write(buffer, 0, read)
                            downloaded += read
                            require(downloaded <= 536870912L) { "Download too large" }
                            if (downloaded - reported >= 524288L || downloaded == total) {
                                reported = downloaded
                                onProgress(downloaded, total)
                            }
                        }
                        if (total != null && downloaded != total) throw java.io.EOFException()
                        output.flush()
                    }
                }
            }

            destinationFile
        }.onFailure { destinationFile.delete() }
        val first = attempt()
        currentCoroutineContext().ensureActive()
        if (first.exceptionOrNull() !is java.io.IOException) return first
        kotlinx.coroutines.delay(1500)
        onProgress(0, null)
        val second = attempt()
        currentCoroutineContext().ensureActive()
        return second
    }
}
