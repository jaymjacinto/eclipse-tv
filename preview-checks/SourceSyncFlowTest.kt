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
import kotlinx.serialization.json.jsonObject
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

    @Test fun repairNeedsWorkingPlaylistsMatchingRevisionAndVerifiedArchive() {
        val broken=Json.parseToJsonElement("""{"format":1,"payload":"-"}""").jsonObject
        checkRepair(broken,SourceIssue.PAYLOAD)
    }

    @Test fun readdingPlaylistsAfterAResetRestoresRepairForInvalidPairing() {
        val sealed=AccountSources.seal("recovery-test",AccountSources.generate(),saved)
        val broken=JsonObject(sealed + ("delivery" to Json.parseToJsonElement("[{}]")))
        checkRepair(broken,SourceIssue.MAILBOX,resetAfterRejection=true)
    }

    private fun checkRepair(broken:JsonObject,issue:SourceIssue,resetAfterRejection:Boolean=false) {
        Dispatchers.setMain(Dispatchers.Unconfined)
        val stores=mutableListOf<LiveStore>()
        try {
            runBlocking {
                suspend fun open(storage:Storage):LiveStore {
                    val store=LiveStore(app,EclipseStyle(app,"recovery-test",1)){_,_,_->storage.prefs}
                    stores.add(store)
                    store.ensure(false)
                    withTimeout(8000){while(!store.ready)delay(10)}
                    return store
                }
                val cloud=mockk<EclipseCloud>()
                var remote=SupabaseProfileSettingsBlob(1,broken,"one")
                var backup:JsonObject?=null
                var archiveBlocked=true
                var writes=0
                var proofReads=0
                var outage=false
                var key:String?=null
                val handle="c".repeat(88)
                coEvery {cloud.sourceCopy(any())} coAnswers { remote }
                coEvery {cloud.sourceVault(any(),any(),any())} coAnswers {
                    if(outage)throw SourceSyncFailure(SourceIssue.REJECTED)
                    val data=thirdArg<String>()
                    when(secondArg<String>()){
                        "wrap" -> {key=data;handle}
                        "unwrap" -> {proofReads++;check(data==handle);key}
                        else -> error("unexpected action")
                    }
                }
                coEvery {cloud.archiveSources(any(),any())} coAnswers {
                    if(archiveBlocked)error("archive readback failed")
                    check(secondArg<JsonObject>()==broken)
                    backup=secondArg()
                }
                coEvery {cloud.saveSources(any(),any(),any())} coAnswers {
                    check(backup==broken)
                    check(thirdArg<String>()==remote.updatedAt)
                    val doc=secondArg<JsonObject>()
                    assertFalse(doc.toString().contains("dummy-password"))
                    writes++
                    remote=SupabaseProfileSettingsBlob(1,doc,"new")
                }
                val other=open(Storage(emptyList()))
                other.syncSources(cloud)
                assertEquals(issue.note,other.sourceMessage)
                assertNull(other.sourceReview)
                var storage=Storage(saved)
                var working=open(storage)
                working.syncSources(cloud)
                assertEquals(saved,working.sources)
                assertEquals(issue.note,working.sourceMessage)
                coVerify(exactly=0){cloud.sourceVault(any(),any(),any())}
                val stale=working.sourceReview!!
                working.requestSources()
                working.syncSources(cloud)
                assertSame(stale,working.sourceReview)
                assertEquals(0,writes)
                remote=remote.copy(updatedAt="two")
                working.syncSources(cloud,stale)
                assertEquals(SourceIssue.CHANGED.note,working.sourceMessage)
                assertEquals(0,proofReads)
                working.syncSources(cloud)
                outage=true
                working.syncSources(cloud,working.sourceReview!!)
                assertEquals(SourceIssue.REJECTED.note,working.sourceMessage)
                assertEquals(saved,working.sources)
                assertNull(backup)
                assertEquals(0,writes)
                outage=false
                if(resetAfterRejection) {
                    // A rejected repair leaves the list intact. A fresh install starts empty.
                    working.close()
                    assertEquals(saved,open(storage).sources)
                    storage=Storage(emptyList())
                    working=open(storage)
                    working.requestSources()
                    working.syncSources(cloud)
                    assertEquals(issue.note,working.sourceMessage)
                    assertNull(working.sourceReview)
                    assertEquals(0,writes)
                    assertNull(backup)
                    working.replace(saved)!!.join()
                    working.syncSources(cloud)
                    assertEquals(saved,working.sourceReview!!.local.local)
                    assertEquals(0,writes)
                    working.close()
                    working=open(storage)
                }
                working.syncSources(cloud)
                working.syncSources(cloud,working.sourceReview!!)
                assertEquals(SourceIssue.ARCHIVE.note,working.sourceMessage)
                assertEquals(broken,remote.settingsJson)
                assertEquals(0,writes)
                assertEquals(saved,working.sources)
                archiveBlocked=false
                working.syncSources(cloud)
                val proofsBefore=proofReads
                working.syncSources(cloud,working.sourceReview!!)
                assertEquals(2,proofReads-proofsBefore)
                assertEquals(broken,backup)
                assertTrue(working.recoveryReady)
                assertNull(working.sourceReview)
                assertEquals(1,writes)
                working.close()
                assertEquals(saved,open(storage).sources)
                other.syncSources(cloud)
                assertEquals(saved,other.sources)
                assertTrue(other.recoveryReady)
                assertEquals(1,writes)
            }
        } finally {
            stores.forEach {it.close()}
            Dispatchers.resetMain()
        }
    }

    @Test fun firstUpgradeCannotSilentlyRemoveWorkingPlaylists() {
        Dispatchers.setMain(Dispatchers.Unconfined)
        val storage=Storage(saved)
        val key=AccountSources.generate()
        storage.prefs.write(0,Json.encodeToString(SourceBook(saved,saved,key,true)))
        val cloud=mockk<EclipseCloud>()
        val handle="d".repeat(88)
        val different=provider.copy(label="Other",address="https://other.invalid/list.m3u")
        fun record(rows:List<Source>)=JsonObject(AccountSources.seal("first-upgrade",key,rows)+
            ("accountKey" to kotlinx.serialization.json.JsonPrimitive(handle)))
        var remote=SupabaseProfileSettingsBlob(1,record(listOf(different)),"one")
        var writes=0
        coEvery {cloud.sourceCopy(any())} coAnswers {remote}
        coEvery {cloud.sourceVault(any(),"unwrap",handle)} returns key
        coEvery {cloud.saveSources(any(),any(),any())} coAnswers {
            check(thirdArg<String>()=="one")
            writes++
            remote=SupabaseProfileSettingsBlob(1,secondArg(),"two")
        }
        val tv=LiveStore(app,EclipseStyle(app,"first-upgrade",1)){_,_,_->storage.prefs}
        try {
            runBlocking {
                tv.ensure(false)
                withTimeout(8000){while(!tv.ready)delay(10)}
                tv.syncSources(cloud)
                assertEquals(saved,tv.sources)
                assertEquals(0,writes)
                assertFalse(tv.recoveryReady)
                val review=tv.sourceReview!!
                assertTrue(review.merge)
                tv.syncSources(cloud,review)
                assertTrue(tv.recoveryReady)
                assertEquals(listOf(different)+saved,tv.sources)
                assertEquals(tv.sources,AccountSources.unseal("first-upgrade",key,remote.settingsJson))
                assertEquals(1,writes)
                coVerify(exactly=0){cloud.archiveSources(any(),any())}
                // After this one-time check, deliberate removals elsewhere still sync.
                remote=SupabaseProfileSettingsBlob(1,record(saved),"three")
                tv.syncSources(cloud)
                assertEquals(saved,tv.sources)
                assertNull(tv.sourceReview)
                assertEquals(1,writes)
            }
        } finally {
            tv.close()
            Dispatchers.resetMain()
        }
    }
}
