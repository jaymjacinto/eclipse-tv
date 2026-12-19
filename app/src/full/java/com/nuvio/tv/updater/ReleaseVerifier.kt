package com.nuvio.tv.updater

import android.content.Context
import android.content.pm.PackageManager
import com.nuvio.tv.BuildConfig
import com.nuvio.tv.updater.model.AppUpdate
import java.io.File
import java.security.MessageDigest

@Suppress("DEPRECATION")
internal fun verifyRelease(context: Context, update: AppUpdate, file: File) {
    require(file.length() == update.assetSizeBytes) { "Incomplete download" }
    val digest = MessageDigest.getInstance("SHA-256")
    file.inputStream().use { stream ->
        val bytes = ByteArray(65536)
        while (true) {
            val n = stream.read(bytes)
            if (n < 0) break
            digest.update(bytes, 0, n)
        }
    }
    require(digest.digest().joinToString("") { "%02x".format(it) } == update.sha256) { "Download checksum mismatch" }
    val pm = context.packageManager
    val apk = requireNotNull(pm.getPackageArchiveInfo(file.path, PackageManager.GET_SIGNATURES))
    val installed = pm.getPackageInfo(context.packageName, PackageManager.GET_SIGNATURES)
    require(apk.packageName == context.packageName && apk.versionName == update.tag &&
        apk.versionCode.toLong() == update.versionCode && apk.versionCode > BuildConfig.VERSION_CODE)
    val signatures = requireNotNull(installed.signatures)
    require(signatures.isNotEmpty() && signatures.contentEquals(apk.signatures)) { "Unexpected signing certificate" }
}
