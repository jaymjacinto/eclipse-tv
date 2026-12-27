package com.nuvio.tv.live

import android.app.Application
import com.nuvio.tv.EclipseCloud
import com.nuvio.tv.EclipseStyle
import com.nuvio.tv.core.profile.ProtectedProfilePreferences
import com.nuvio.tv.data.remote.supabase.SupabaseProfileSettingsBlob
import io.mockk.*
import kotlinx.coroutines.*
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/** Two installations with independent storage. Only the cloud transport and device vault are simulated. */
@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class SourceSyncFlowTest {
    private val app get() = RuntimeEnvironment.getApplication()
    private val provider = Source("Sample", "https://example.invalid", "demo", "dummy-password")
    private val guide = Source("Guide", "https://guide.invalid/list.xml", onlyGuide = true)
    private val saved = listOf(provider, guide)

    private class Storage(initial: List<Source>) {
        private val values = mutableMapOf(0 to Json.encodeToString(SourceBook(initial)))
        val prefs = mockk<ProtectedProfilePreferences>().also { p ->
            every { p.read(any(), true) } answers { values[firstArg<Int>()] }
            every { p.write(any(), any()) } answers { values[firstArg<Int>()] = secondArg<String>() }
        }
    }

    @Test fun restoreRetryAndUpdateAcrossTwoInstallations() {
        Dispatchers.setMain(Dispatchers.Unconfined)
        val stores = mutableListOf<LiveStore>()
        try {
            runBlocking {
                val cloud = mockk<EclipseCloud>()
                var remote: SupabaseProfileSettingsBlob? = null
                var reads = 0
                var writes = 0
                var unlocks = 0
                var outage: SourceIssue? = null
                var cancelled = false
                var failRead = false
                var failWrite = false
                var onRead: (() -> Unit)? = null
                var key: String? = null
                val handle = "a".repeat(88)
                coEvery { cloud.sourceCopy(any()) } coAnswers {
                    reads++
                    onRead?.invoke()
                    if (failRead) error("A private response must never appear in the UI")
                    if (cancelled) throw CancellationException("test interruption")
                    remote
                }
                coEvery { cloud.sourceVault(any(), any(), any()) } coAnswers {
                    outage?.let { throw SourceSyncFailure(it) }
                    val value = thirdArg<String>()
                    when (secondArg<String>()) {
                        "wrap" -> { key = value; handle }
                        "unwrap" -> { unlocks++; check(value == handle); key }
                        else -> error("Unexpected action")
                    }
                }
                coEvery { cloud.saveSources(any(), any(), any()) } coAnswers {
                    if (failWrite) error("Guarded upload interrupted")
                    check(remote?.updatedAt == thirdArg<String?>())
                    val doc = secondArg<JsonObject>()
                    assertFalse(doc.toString().contains("dummy-password"))
                    writes++
                    remote = SupabaseProfileSettingsBlob(1, doc, "revision-$writes")
                }
                suspend fun device(storage: Storage, profile: Int): LiveStore {
                    val store = LiveStore(app, EclipseStyle(app, "test-owner", profile)) { _, _, _ -> storage.prefs }
                    stores.add(store)
                    store.ensure(false)
                    withTimeout(8000) { while (!store.ready) delay(10) }
                    return store
                }
                // The upload fails safely while the old installation lacks the recovery address.
                val local = Storage(saved)
                val a = device(local, 1)
                outage = SourceIssue.CONFIG
                a.syncSources(cloud)
                assertEquals(saved, a.sources)
                assertEquals(0, writes)
                assertFalse(a.recoveryReady)
                a.close()

                // Update that installation in place and verify its protected sources survive.
                val updated = device(local, 1)
                outage = null
                failWrite = true
                updated.syncSources(cloud)
                assertEquals(SourceIssue.UPLOAD.note, updated.sourceMessage)
                assertEquals(saved, updated.sources)
                assertNull(remote)
                failWrite = false
                updated.syncSources(cloud)
                assertTrue(updated.recoveryReady)
                assertEquals(1, writes)
                updated.close()

                val other = Storage(emptyList())
                val b = device(other, 2)
                failRead = true
                b.syncSources(cloud)
                assertEquals(SourceIssue.DOWNLOAD.note, b.sourceMessage)
                assertTrue(b.sources.isEmpty())
                failRead = false
                cancelled = true
                b.syncSources(cloud)
                assertEquals(SourceIssue.TIMEOUT.note, b.sourceMessage)
                assertFalse(b.linking)
                cancelled = false
                outage = SourceIssue.NETWORK
                b.syncSources(cloud)
                assertEquals(SourceIssue.NETWORK.note, b.sourceMessage)
                assertTrue(b.sources.isEmpty())
                assertEquals(1, writes)
                outage = null
                b.editingSource = true
                b.syncSources(cloud)
                assertTrue(b.sources.isEmpty())
                b.editingSource = false
                b.requestSources()
                b.syncSources(cloud)
                assertEquals(saved, b.sources)
                assertFalse(b.enabled)
                assertTrue(b.recoveryReady)
                assertTrue(b.lastSourceSync > 0L)
                assertEquals(1, writes)
                val verified = unlocks
                onRead = { assertTrue(b.linking); b.requestSources() }
                b.syncSources(cloud)
                onRead = null
                assertEquals(verified, unlocks)
                outage = SourceIssue.REJECTED
                b.syncSources(cloud)
                assertFalse(b.recoveryReady)
                assertEquals(saved, b.sources)
                outage = null
                b.syncSources(cloud)
                assertEquals(verified + 1, unlocks)
                assertTrue(b.recoveryReady)
                assertEquals(1, writes)
                assertTrue(reads >= 9)
                b.close()
                val reopened = device(other, 3)
                assertEquals(saved, reopened.sources)
            }
        } finally {
            stores.forEach { it.close() }
            Dispatchers.resetMain()
        }
    }
}
