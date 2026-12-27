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
    BACKUP("Playlist preparation failed. Local playlists are unchanged."),
    MISSING("A previously synced playlist backup is missing from the account."),
    FORMAT("Unrecognized playlist backup format. The account copy was left untouched."),
    EMPTY("The account returned a blank playlist record."),
    ENVELOPE("The account recovery key has an invalid format."),
    PAYLOAD("The encrypted playlist record is incomplete."),
    UNLOCK("The recovered key could not authenticate the saved playlists."),
    CONTENT("The backup opened, but its playlist entries are incompatible."),
    MERGE("Combining the two lists would exceed the playlist limit."),
    DEVICE("This TV could not open its secure pairing key for the older backup."),
    MAILBOX("The older backup has invalid or full pairing data."),
    PAIRING("The older backup’s pairing reply could not be verified."),
    LEGACY("Older backup · Waiting for the original TV to share access."),
    ARCHIVE("Couldn’t verify a safety copy. The account backup was left untouched."),
    VERIFY("The new backup could not be reopened. Your local playlists are safe."),
    KEY_SERVICE("Account recovery failed during the key request. Local playlists are unchanged."),
    SIZE("This playlist backup exceeds the account size limit."),
    UPLOAD("Couldn’t confirm the upload. Your local sources are safe. Retrying automatically."),
    STORAGE("Couldn’t save the restored sources on this TV. Check available storage."),
    CHANGED("Sources changed during sync. Retrying automatically.")
}

internal class SourceSyncFailure(val issue: SourceIssue) : Exception()

internal inline fun <T> sourceStage(issue: SourceIssue, block: () -> T): T = try {
    block()
} catch (e: CancellationException) {
    throw e
} catch (e: SourceSyncFailure) {
    throw e
} catch (_: Exception) {
    throw SourceSyncFailure(issue)
}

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
