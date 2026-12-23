package com.nuvio.tv.live

import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import java.security.*
import java.security.interfaces.RSAPublicKey
import java.security.spec.MGF1ParameterSpec
import java.security.spec.X509EncodedKeySpec
import javax.crypto.Cipher
import javax.crypto.spec.OAEPParameterSpec
import javax.crypto.spec.PSource
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.*
import okio.ByteString.Companion.decodeBase64
import okio.ByteString.Companion.decodeHex
import okio.ByteString.Companion.toByteString

// The authenticated account's guarded settings record doubles as a mailbox.
// A second device needs only a public key on the server. Its private key stays
// in Android Keystore. Never use a user ID, device ID or app constant as a key.
internal object SourceExchange {
    private const val LIFE=7L*24*60*60*1000
    private const val MAX=24
    private val oaep=OAEPParameterSpec("SHA-256","MGF1",MGF1ParameterSpec.SHA1,PSource.PSpecified.DEFAULT)

    @Synchronized fun device(owner:String):KeyPair {
        val alias="eclipse.source.receiver.$owner"
        val ks=KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        val privateKey=ks.getKey(alias,null) as? PrivateKey
        if(privateKey!=null) return KeyPair(ks.getCertificate(alias).publicKey,privateKey)
        val spec=KeyGenParameterSpec.Builder(alias,KeyProperties.PURPOSE_DECRYPT)
            .setKeySize(2048).setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_RSA_OAEP)
            .setDigests(KeyProperties.DIGEST_SHA256,KeyProperties.DIGEST_SHA1).build()
        return KeyPairGenerator.getInstance(KeyProperties.KEY_ALGORITHM_RSA,"AndroidKeyStore")
            .apply { initialize(spec) }.generateKeyPair()
    }

    @Serializable private data class Delivery(val receiver:String,val expires:Long,val wrapped:String="")
    class Step(val next:SourceBook?,val write:JsonObject?)
    private fun encrypt(account:String,code:String,receiver:String):String {
        val bytes=requireNotNull(receiver.decodeBase64()).toByteArray()
        val publicKey=KeyFactory.getInstance("RSA").generatePublic(X509EncodedKeySpec(bytes)) as RSAPublicKey
        require(publicKey.modulus.bitLength()==2048 && publicKey.publicExponent==java.security.spec.RSAKeyGenParameterSpec.F4)
        val payload=account.encodeToByteArray().toByteString().sha256().toByteArray()+code.decodeHex().toByteArray()
        return Cipher.getInstance("RSA/ECB/OAEPPadding").run {
            init(Cipher.ENCRYPT_MODE,publicKey,oaep)
            doFinal(payload).toByteString().base64()
        }
    }
    private fun decrypt(account:String,privateKey:PrivateKey,wrapped:String):String {
        val result=Cipher.getInstance("RSA/ECB/OAEPPadding").run {
            init(Cipher.DECRYPT_MODE,privateKey,oaep)
            doFinal(requireNotNull(wrapped.decodeBase64()).toByteArray())
        }
        require(result.size==48 && result.copyOf(32).contentEquals(account.encodeToByteArray().toByteString().sha256().toByteArray()))
        return result.copyOfRange(32,48).toByteString().hex()
    }

    fun attachKey(step:Step,remote:JsonObject?,wrapped:String?):JsonObject? {
        if(wrapped==null)return step.write
        require(wrapped.matches(Regex("[0-9a-f]{88}")))
        if(step.write==null && remote?.get("accountKey")==JsonPrimitive(wrapped))return null
        val doc=requireNotNull(step.write ?: remote)
        return JsonObject((doc-"delivery")+("accountKey" to JsonPrimitive(wrapped))).also {
            require(it.toString().length<=64000)
        }
    }

    // Only called after a successful account-scoped pull. Validate the ciphertext
    // before answering any requests. Retain replies briefly for offline receivers.
    fun step(account:String,before:SourceBook,remote:JsonObject?,now:Long,device:()->KeyPair):Step {
        require(account.isNotBlank())
        if(remote==null){
            check(!before.established)
            if(before.local.isEmpty())return Step(before,null)
            check(before.code.isNotEmpty())
            return Step(SourceBook(before.local,before.local,before.code,true),
                AccountSources.seal(account,before.code,before.local))
        }
        require(remote.toString().length<=64000 && remote["format"]?.jsonPrimitive?.int==1)
        require(remote["payload"]?.jsonPrimitive?.content?.decodeBase64()?.size?.let { it>=28 }==true)
        val mailbox=remote["delivery"]?.let { Json.decodeFromJsonElement<List<Delivery>>(it) }.orEmpty()
        require(mailbox.size<=MAX && mailbox.all {it.receiver.length<=480 && it.wrapped.length<=360})
        val active=mailbox.filter { it.expires>now && it.expires<=now+2*LIFE }
        fun attach(base:JsonObject,requests:List<Delivery>):JsonObject {
            require(requests.size<=MAX)
            val fields=base-"delivery"
            val result=JsonObject(if(requests.isEmpty()) fields else fields+("delivery" to Json.encodeToJsonElement(requests)))
            require(result.toString().length<=64000)
            return result
        }
        var secret=before.code
        var other=if(secret.isEmpty())null else runCatching {AccountSources.unseal(account,secret,remote)}.getOrNull()
        if(remote.containsKey("accountKey")){
            val rows=requireNotNull(other)
            val merged=AccountSources.merge(before.baseline,before.local,rows)
            val changed=if(merged==rows)null else AccountSources.seal(account,secret,merged)
            return Step(SourceBook(merged,merged,secret,true),changed)
        }
        if(other==null){
            check(!before.established)
            val pair=device()
            val receiver=pair.public.encoded.toByteString().base64()
            val mine=active.firstOrNull {it.receiver==receiver}
            if(mine==null)return Step(null,attach(remote,active+Delivery(receiver,now+LIFE)))
            if(mine.wrapped.isEmpty())return Step(null,null)
            secret=decrypt(account,pair.private,mine.wrapped)
            other=AccountSources.unseal(account,secret,remote)
        }
        val shared=AccountSources.merge(before.baseline,before.local,other)
        val answered=active.mapNotNull { msg->
            if(msg.wrapped.isNotEmpty())msg else runCatching {
                msg.copy(wrapped=encrypt(account,secret,msg.receiver))
            }.getOrNull()
        }
        val payload=if(shared==other)remote else AccountSources.seal(account,secret,shared)
        val write=if(payload===remote && mailbox==answered)null else attach(payload,answered)
        return Step(SourceBook(shared,shared,secret,true),write)
    }
}
