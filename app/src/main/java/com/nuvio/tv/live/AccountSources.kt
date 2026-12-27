package com.nuvio.tv.live

import com.nuvio.tv.core.profile.ProfileManager
import com.nuvio.tv.core.profile.ProtectedProfilePreferences
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.*
import okio.ByteString.Companion.decodeBase64
import okio.ByteString.Companion.decodeHex
import okio.ByteString.Companion.toByteString

// Only stored inside the account's Keystore-protected preferences. Neither the key
// nor the baseline belongs to a style snapshot, diagnostic report or saved UI state.
@Serializable
internal data class SourceBook(val local:List<Source>, val baseline:List<Source> = emptyList(),
                               val code:String="",val established:Boolean=false,
                               val confirmedClear:Boolean=false) {
    override fun toString()="Protected TV sources"
}

internal object AccountSources {
    const val LIMIT=96
    private val random=SecureRandom()
    fun generate()=ByteArray(16).also(random::nextBytes).toByteString().hex()
    fun normalized(code:String)=code.filterNot { it.isWhitespace() || it=='-' }.lowercase()
    fun checkList(rows: List<Source>):List<Source> {
        require(rows.size<=LIMIT && rows.distinct().size==rows.size && rows.all {it.valid()})
        return rows
    }

    // New TVs contribute local sources once. Later removals on either side win
    // over unmodified records. Distinct additions survive offline edits.
    fun merge(old:List<Source>,local:List<Source>,cloud:List<Source>):List<Source> {
        if(local==old) return checkList(cloud)
        if(cloud==old) return checkList(local)
        return checkList((cloud.filter {it !in old || it in local} + local.filter {it !in old}).distinct())
    }

    @Synchronized fun open(v:ProtectedProfilePreferences):SourceBook {
        val existing=v.read(0,true)
        if(existing!=null) return Json.decodeFromString<SourceBook>(existing).also { checkList(it.local) }
        val migrated=(1..ProfileManager.MAX_PROFILES).flatMap { id ->
            Json.decodeFromString<List<Source>>(v.read(id,true)?:"[]")
        }.distinct()
        return SourceBook(checkList(migrated)).also { v.write(0,Json.encodeToString(it)) }
    }

    @Synchronized fun commit(v:ProtectedProfilePreferences,expected:SourceBook,next:SourceBook) {
        check(open(v)==expected)
        v.write(0,Json.encodeToString(next))
    }

    private fun cipher(mode:Int,account:String,key:String,iv:ByteArray):Cipher {
        require(account.isNotBlank() && key.length==32 && iv.size==12)
        return Cipher.getInstance("AES/GCM/NoPadding").apply {
            init(mode,SecretKeySpec(key.decodeHex().toByteArray(),"AES"),GCMParameterSpec(128,iv))
            updateAAD("eclipse_tv_sources_1/$account".toByteArray())
        }
    }
    fun seal(account:String,key:String,list:List<Source>):JsonObject {
        val nonce=ByteArray(12).also(random::nextBytes)
        val bytes=cipher(Cipher.ENCRYPT_MODE,account,key,nonce)
            .doFinal(Json.encodeToString(checkList(list)).toByteArray())
        return buildJsonObject {
            put("format",1)
            put("payload",(nonce+bytes).toByteString().base64())
        }.also { if(it.toString().length>64000) throw SourceSyncFailure(SourceIssue.SIZE) }
    }
    fun unseal(account:String,key:String,doc:JsonObject):List<Source> {
        require(doc["format"]?.jsonPrimitive?.int==1 && doc.toString().length<=64000)
        val bytes=requireNotNull(doc.getValue("payload").jsonPrimitive.content.decodeBase64()).toByteArray()
        require(bytes.size>=28)
        val plain=sourceStage(SourceIssue.UNLOCK) {
            cipher(Cipher.DECRYPT_MODE,account,key,bytes.copyOf(12)).doFinal(bytes,12,bytes.size-12)
        }
        return sourceStage(SourceIssue.CONTENT) {
            checkList(Json.decodeFromString<List<Source>>(plain.decodeToString()))
        }
    }
}
