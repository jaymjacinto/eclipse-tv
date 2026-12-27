package com.nuvio.tv.live

import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.*
import org.junit.Assert.*
import org.junit.Test

class SourceRecoveryTest {
    private val key=AccountSources.generate()
    private val rows=listOf(Source("Sample","https://sample.invalid/list.m3u"))
    private val legacy=AccountSources.seal("owner",key,rows)
    private val handle="b".repeat(88)
    private val current=JsonObject(legacy+("accountKey" to JsonPrimitive(handle)))
    private val fresh=SourceBook(emptyList())
    private val original=SourceBook(rows,rows,key,true)
    private val vault:suspend (String,String)->String?={action,data ->
        when(action) {
            "wrap" -> handle.takeIf { data==key }
            "unwrap" -> key.takeIf { data==handle }
            else -> error("unexpected operation")
        }
    }
    private fun stale(data:JsonObject)=JsonObject(data+("delivery" to JsonPrimitive("unreadable")))
    private fun issue(data:JsonObject?,local:SourceBook=fresh):SourceIssue {
        val error=runCatching {
            runBlocking { SignInSources.prepare("owner",local,data,vault,true){ error("key store unavailable") } }
        }.exceptionOrNull()
        return (error as SourceSyncFailure).issue
    }

    @Test fun independentPairingMetadataCannotBreakCurrentSignIn()=runBlocking {
        val recovered=SignInSources.prepare("owner",fresh,stale(current),vault){error("No pairing")}
        assertEquals(rows,recovered.step.next!!.local)
        assertEquals(current,recovered.update)
        assertTrue(recovered.recoverable)
        val read=SignInSources.prepare("owner",fresh,recovered.update,vault){error("No pairing")}
        assertNull(read.update)
    }

    @Test fun onlyOriginalHolderCanUpgradeBrokenLegacyPairingWithoutReplacingPayload()=runBlocking {
        assertEquals(SourceIssue.MAILBOX,issue(stale(legacy)))
        val upgraded=SignInSources.prepare("owner",original,stale(legacy),vault){error("No pairing")}
        assertEquals(current,upgraded.update)
        assertEquals(rows,upgraded.step.next!!.local)
        val denied=runCatching {
            SignInSources.prepare("owner",original,stale(legacy),{_,_->null}){error("No pairing")}
        }
        assertTrue(denied.exceptionOrNull() is SignInSources.Pending)
    }

    @Test fun exactFailureSurvivesInsteadOfGenericPending() {
        assertEquals(SourceIssue.MISSING,issue(null,original))
        assertEquals(SourceIssue.EMPTY,issue(JsonObject(emptyMap())))
        assertEquals(SourceIssue.FORMAT,issue(buildJsonObject { put("format",2) }))
        assertEquals(SourceIssue.PAYLOAD,issue(buildJsonObject { put("format",1) }))
        assertEquals(SourceIssue.DEVICE,issue(legacy))
        assertEquals(SourceIssue.ENVELOPE,issue(JsonObject(current+("accountKey" to JsonNull))))
        val unrelated=AccountSources.seal("other",key,rows)
        assertEquals(SourceIssue.UNLOCK,issue(JsonObject(unrelated+("accountKey" to JsonPrimitive(handle)))))
    }

    @Test fun repairIsNeverOfferedForServiceFailureOrAnUnrecognizedFormat() {
        for (issue in listOf(SourceIssue.REJECTED,SourceIssue.SERVER,SourceIssue.NETWORK,
            SourceIssue.DOWNLOAD,SourceIssue.CONTENT,SourceIssue.SIZE,SourceIssue.MERGE)) {
            assertFalse(SignInSources.canRepair(issue,current))
        }
        assertFalse(SignInSources.canRepair(SourceIssue.PAYLOAD,JsonObject(current+("extra" to JsonNull))))
        assertFalse(SignInSources.canRepair(SourceIssue.UNLOCK,JsonObject(current+("format" to JsonPrimitive(2)))))
        assertTrue(SignInSources.canRepair(SourceIssue.UNLOCK,current))
        assertTrue(SignInSources.canRepair(SourceIssue.MAILBOX,stale(legacy)))
    }
}
