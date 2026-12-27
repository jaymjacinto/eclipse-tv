package com.nuvio.tv.live

import com.nuvio.tv.EclipseCloud
import com.nuvio.tv.EclipseStyle
import com.nuvio.tv.core.auth.AuthManager
import com.nuvio.tv.core.profile.ProfileManager
import io.github.jan.supabase.postgrest.Postgrest
import io.mockk.*
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.runTest
import org.junit.Assert.*
import org.junit.Test

class SourceRetryTest {
    @Test fun timeoutAndCancelledChildDoNotEndTheNextCheck() = runTest {
        val timedOut = runCatching { sourceRequest(50) { awaitCancellation() } }.exceptionOrNull()
        assertEquals(SourceIssue.TIMEOUT, (timedOut as SourceSyncFailure).issue)
        val interrupted = runCatching { sourceRequest { throw CancellationException() } }.exceptionOrNull()
        assertEquals(SourceIssue.TIMEOUT, (interrupted as SourceSyncFailure).issue)
        assertEquals("ok", sourceRequest { "ok" })
    }

    @Test fun leavingTheProfileReallyCancelsTheRequest() = runTest {
        val started = CompletableDeferred<Unit>()
        var retried = false
        val job = launch {
            try {
                sourceRequest { started.complete(Unit); awaitCancellation() }
            } catch (_: SourceSyncFailure) { retried = true }
        }
        started.await()
        job.cancelAndJoin()
        assertFalse(retried)
    }

    @Test fun rejectedSessionUsesANewTokenOnlyOnce() = runTest {
        val seen = mutableListOf<String>()
        val result = recoverWithSession({ "expired" }, { "renewed" }) {
            seen += it
            if (it == "expired") throw SourceSyncFailure(recoveryHttpIssue(401))
            "verified"
        }
        assertEquals("verified", result)
        assertEquals(listOf("expired", "renewed"), seen)
    }

    @Test fun noRetryWithSameSessionOrAfterDenial() = runTest {
        for (status in listOf(401, 403, 429, 503)) {
            var requests = 0
            var renewals = 0
            val failure = runCatching {
                recoverWithSession({ "original" }, { renewals++; "original" }) {
                    requests++
                    throw SourceSyncFailure(recoveryHttpIssue(status))
                }
            }.exceptionOrNull()
            assertEquals(recoveryHttpIssue(status), (failure as SourceSyncFailure).issue)
            assertEquals(1, requests)
            assertEquals(if (status == 401) 1 else 0, renewals)
        }
    }

    @Test fun linkedOrUnknownOwnerCannotReadPlaylistCredentials() = runTest {
        val auth = mockk<AuthManager>()
        val profiles = mockk<ProfileManager>()
        val api = mockk<Postgrest>()
        val style = mockk<EclipseStyle>()
        every { auth.currentUserId } returns "viewer"
        every { style.account } returns "viewer"
        every { style.id } returns 2
        every { profiles.activeProfileReady } returns MutableStateFlow(true)
        every { profiles.activeProfileId } returns MutableStateFlow(2)
        coEvery { auth.refreshSessionIfJwtExpired(any()) } returns false
        val service = EclipseCloud(auth, profiles, api)
        for ((owner, issue) in listOf(null to SourceIssue.OWNER, "other" to SourceIssue.LINKED)) {
            coEvery { auth.getEffectiveUserId(false) } returns owner
            val failure = runCatching { service.sourceCopy(style) }.exceptionOrNull()
            assertEquals(issue, (failure as SourceSyncFailure).issue)
        }
        verify { api wasNot Called }
    }
}
