package com.nuvio.tv.live

import java.security.KeyPair
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.*

// A successful upload must be usable on a fresh install. Never publish a new
// device-only backup if the account service cannot recover its key.
internal object SignInSources {
    class Pending : Exception()
    class Plan(val step:SourceExchange.Step, val update:JsonObject?, val recoverable:Boolean)

    suspend fun prepare(account:String, before:SourceBook, doc:JsonObject?,
                        vault:suspend (String,String)->String?, verifyExisting:Boolean=false, device:()->KeyPair):Plan {
        val envelope=doc?.get("accountKey")?.jsonPrimitive?.content
        // An empty or partially restored installation must never imply a deletion.
        // Only a deliberate last-source removal sets the durable confirmation bit.
        val base=if(before.local.isEmpty() && before.baseline.isNotEmpty() && !before.confirmedClear)
            before.copy(baseline=emptyList()) else before
        val input=if(envelope!=null && (!base.established || verifyExisting || base.code.isEmpty())) {
            base.copy(code=vault("unwrap",envelope) ?: throw Pending())
        } else base
        val step=withContext(Dispatchers.IO) {
            SourceExchange.step(account,input,doc,System.currentTimeMillis(),device)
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
