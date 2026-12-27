package com.nuvio.tv.live

import java.security.KeyPair
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.*

internal val sourceEnvelopePattern = Regex("[0-9a-f]{88}")
private val recoveryFields = setOf("format", "payload", "accountKey", "delivery")

// A successful upload must be usable on a fresh install. Never publish a new
// device-only backup if the account service cannot recover its key.
internal object SignInSources {
    class Pending : Exception()
    class Plan(val step:SourceExchange.Step, val update:JsonObject?, val recoverable:Boolean)

    fun envelope(doc:JsonObject?):String? {
        val field=doc?.get("accountKey") ?: return null
        return (field as? JsonPrimitive)?.takeIf { it.isString }?.content
            ?.takeIf { it.matches(sourceEnvelopePattern) } ?: throw SourceSyncFailure(SourceIssue.ENVELOPE)
    }

    // Never mistake a different settings namespace or a future format for a
    // broken source record. A repair also requires a separate verified archive.
    fun canRepair(issue:SourceIssue,doc:JsonObject?):Boolean {
        if(doc==null)return issue==SourceIssue.MISSING
        if(doc.isEmpty())return issue==SourceIssue.EMPTY
        if((doc["format"] as? JsonPrimitive)?.intOrNull!=1 ||
            doc.keys.any { it !in recoveryFields })return false
        return when(issue) {
            SourceIssue.ENVELOPE, SourceIssue.PAYLOAD, SourceIssue.UNLOCK, SourceIssue.DEVICE,
            SourceIssue.MAILBOX, SourceIssue.PAIRING, SourceIssue.LEGACY -> true
            else -> false
        }
    }

    suspend fun prepare(account:String, before:SourceBook, doc:JsonObject?,
                        vault:suspend (String,String)->String?, verifyExisting:Boolean=false, device:()->KeyPair):Plan {
        val envelope=envelope(doc)
        // An empty or partially restored installation must never imply a deletion.
        // Only a deliberate last-source removal sets the durable confirmation bit.
        val base=if(before.local.isEmpty() && before.baseline.isNotEmpty() && !before.confirmedClear)
            before.copy(baseline=emptyList()) else before
        val input=if(envelope!=null && (!base.established || verifyExisting || base.code.isEmpty())) {
            base.copy(code=vault("unwrap",envelope) ?: throw Pending())
        } else base
        val step=try {
            withContext(Dispatchers.IO) {
                SourceExchange.step(account,input,doc,System.currentTimeMillis(),device)
            }
        } catch(e:SourceSyncFailure) {
            // Only the original holder can upgrade a legacy record whose pairing
            // data is unreadable. Prove both the payload and the new envelope first.
            if(e.issue!=SourceIssue.MAILBOX || doc==null || input.code.isEmpty())throw e
            val candidate=withContext(Dispatchers.IO) {
                AccountSources.unseal(account,input.code,doc)
                SourceExchange.step(account,input,JsonObject(doc-"delivery"),System.currentTimeMillis(),device)
            }
            val wrapped=vault("wrap",input.code)?.takeIf { vault("unwrap",it)==input.code } ?: throw Pending()
            return Plan(candidate,SourceExchange.attachKey(candidate,doc,wrapped),true)
        }
        val key=step.next?.code?.takeIf { it.isNotEmpty() }
        val verified=envelope ?: key?.let {
            vault("wrap",it)?.takeIf { wrapped -> vault("unwrap",wrapped)==key }
        }
        if(key!=null && verified==null && doc==null) throw Pending()
        // A legacy mailbox can still deliver its key while recovery is unavailable.
        return Plan(step,SourceExchange.attachKey(step,doc,verified),verified!=null)
    }
}
