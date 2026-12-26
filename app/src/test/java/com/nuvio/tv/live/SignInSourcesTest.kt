package com.nuvio.tv.live

import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test

class SignInSourcesTest {
    private val key=AccountSources.generate()
    private val envelope="a".repeat(88)
    private val sources=listOf(
        Source("Test","https://host.invalid","testuser","testpass",epg="https://guide.invalid/a"),
        Source("Guide","https://epg.invalid/tv.xml.gz",onlyGuide=true),
        Source("Playlist","https://tv.invalid/list.m3u?token=test"))
    private val local=SourceBook(sources,code=key)
    private val fresh=SourceBook(emptyList())
    private val vault:suspend (String,String)->String?={action,data ->
        when(action) {
            "wrap" -> envelope.takeIf { data==key }
            "unwrap" -> key.takeIf { data==envelope }
            else -> error("Unexpected operation")
        }
    }

    @Test fun freshLoginOnlyNeedsTheAccount()=runBlocking {
        val doc=SignInSources.prepare("one",local,null,vault){error("pairing")}.update!!
        assertFalse(doc.toString().contains("invalid") || doc.toString().contains(key))
        val restored=SignInSources.prepare("one",fresh,doc,vault){error("pairing")}
        assertEquals(sources,restored.step.next!!.local)
        assertTrue(restored.recoverable)
        assertNull(restored.update)
        assertTrue(runCatching { SignInSources.prepare("two",fresh,doc,vault){error("pairing")} }.isFailure)
    }

    @Test fun neverCommitAnUnrecoverableFirstUpload()=runBlocking {
        for(result in listOf(null,AccountSources.generate())) {
            val attempt=runCatching {
                SignInSources.prepare("one",local,null,{op,_-> if(op=="wrap")envelope else result }){error("pairing")}
            }
            assertTrue(attempt.exceptionOrNull() is SignInSources.Pending)
        }
    }

    @Test fun originalHolderUpgradesLegacyWithoutWaitingForAnotherDevice()=runBlocking {
        val old=AccountSources.seal("one",key,sources)
        val promoted=SignInSources.prepare("one",local,old,vault){error("pairing")}.update!!
        assertEquals(old["payload"],promoted["payload"])
        val restored=SignInSources.prepare("one",fresh,promoted,vault){error("pairing")}
        assertEquals(sources,restored.step.next!!.local)
        val offline=SignInSources.prepare("one",restored.step.next!!,promoted,{_,_->error("unnecessary request")}){error("pairing")}
        assertNull(offline.update)
    }

    @Test fun vaultFailureDoesNotReplaceCloudWithLocalData()=runBlocking {
        val doc=SignInSources.prepare("one",local,null,vault){error("pairing")}.update!!
        val failure=runCatching { SignInSources.prepare("one",fresh,doc,{_,_->null}){error("pairing")} }
        assertTrue(failure.exceptionOrNull() is SignInSources.Pending)
    }

    @Test fun emptyInstallationCannotOverwriteAnExistingBackup()=runBlocking {
        val plan=SignInSources.prepare("one",local,null,vault){error("pairing")}
        val empty=plan.step.next!!.copy(local=emptyList())
        val restored=SignInSources.prepare("one",empty,plan.update,vault){error("pairing")}
        assertEquals(sources,restored.step.next!!.local)
        assertNull(restored.update)
        val clear=SignInSources.prepare("one",empty.copy(confirmedClear=true),plan.update,vault){error("pairing")}
        assertTrue(AccountSources.unseal("one",key,clear.update!!).isEmpty())
    }

    @Test fun recoveryProofMustSucceedEvenIfThisInstallHasTheKey()=runBlocking {
        val plan=SignInSources.prepare("one",local,null,vault){error("pairing")}
        val original=plan.step.next!!
        val failed=runCatching {
            SignInSources.prepare("one",original,plan.update,{_,_->null},true){error("pairing")}
        }
        assertTrue(failed.exceptionOrNull() is SignInSources.Pending)
        val recovered=SignInSources.prepare("one",original,plan.update,vault,true){error("pairing")}
        assertTrue(recovered.recoverable)
        assertNull(recovered.update)
    }

    @Test fun updatedCredentialsAndGuideReturnOnFreshSignIn()=runBlocking {
        val initial=SignInSources.prepare("one",local,null,vault){error("pairing")}
        val edited=sources.toMutableList().apply {
            set(0,first().copy(password="changed",epg="https://tv.invalid/guide2"))
        }
        val sync=SignInSources.prepare("one",initial.step.next!!.copy(local=edited),initial.update,vault){error("pairing")}
        val second=SignInSources.prepare("one",fresh,sync.update,vault){error("pairing")}
        assertEquals(edited.toSet(),second.step.next!!.local.toSet())
        assertFalse(sync.update.toString().contains("changed"))
    }
}
