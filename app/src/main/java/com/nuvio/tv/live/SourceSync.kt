package com.nuvio.tv.live

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withTimeout

// All messages are fixed strings. Never display an HTTP body, session, URL, or provider data.
internal enum class SourceIssue(val note: String) {
    OWNER("Couldn’t verify the account owner. Check your connection and try again."),
    LINKED("Sign in directly with the account that owns the playlists. Linked accounts cannot restore logins."),
    SESSION("Check your sign-in under Accounts, then choose Check now."),
    SERVER("Playlist recovery requires the official account server."),
    CONFIG("This build has no account recovery service. Your local sources are safe."),
    UNAVAILABLE("The recovery service is unavailable. Your local sources are safe."),
    REJECTED("The recovery service declined this backup. Keep the app with your channels installed."),
    NETWORK("Couldn’t reach the recovery service. Check your connection."),
    WAIT("Too many recovery requests. Eclipse will retry automatically."),
    TIMEOUT("The playlist sync timed out. Eclipse will retry automatically."),
    DOWNLOAD("Couldn’t read the playlist backup. Check the connection and account."),
    BACKUP("Couldn’t open this backup. Keep the installation with your working channels."),
    UPLOAD("Couldn’t confirm the upload. Your local sources are safe. Retrying automatically."),
    STORAGE("Couldn’t save the restored sources on this TV. Check available storage."),
    CHANGED("Sources changed during sync. Retrying automatically.")
}

internal class SourceSyncFailure(val issue: SourceIssue) : Exception()

internal fun recoveryHttpIssue(status: Int): SourceIssue = when (status) {
    401 -> SourceIssue.SESSION
    403 -> SourceIssue.REJECTED
    429 -> SourceIssue.WAIT
    else -> SourceIssue.UNAVAILABLE
}

// A timed-out RPC or a cancelled child request must not end the foreground polling job.
// Real profile changes, sign-out and leaving the foreground still cancel it immediately.
internal suspend fun <T> sourceRequest(timeoutMs: Long = 35_000L, request: suspend () -> T): T =
    try {
        withTimeout(timeoutMs) { request() }
    } catch (e: CancellationException) {
        currentCoroutineContext().ensureActive()
        throw SourceSyncFailure(SourceIssue.TIMEOUT)
    }

internal suspend fun recoverWithSession(
    token: () -> String?,
    renew: suspend (String) -> String?,
    exchange: suspend (String) -> String
): String {
    val original = token() ?: throw SourceSyncFailure(SourceIssue.SESSION)
    return try {
        exchange(original)
    } catch (e: SourceSyncFailure) {
        if (e.issue != SourceIssue.SESSION) throw e
        val next = renew(original)?.takeIf { it != original } ?: throw e
        exchange(next)
    }
}
