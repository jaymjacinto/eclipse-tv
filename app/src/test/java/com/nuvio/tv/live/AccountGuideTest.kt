package com.nuvio.tv.live

import com.nuvio.tv.livetv.ui.*
import org.junit.Assert.*
import org.junit.Test
import com.nuvio.tv.core.profile.ProtectedProfilePreferences
import kotlinx.serialization.json.*
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify

class AccountGuideTest {
    private val provider=Source("Test provider","https://host.invalid","fakeuser","test-password",
        epg="https://guide.invalid/a",agent="Test agent")
    private val guide=Source("Test listings","https://epg.invalid/tv.xml.gz?key=example",onlyGuide=true)
    private val m3u=Source("Test playlist","https://tv.invalid/playlist.m3u?token=demo")

    @Test fun linkTransfersAllFieldsAndRejectsWrongAccountOrKey(){
        val sources=listOf(provider,guide,m3u)
        val key=AccountSources.generate()
        assertEquals(key,AccountSources.normalized(key.uppercase().chunked(4).joinToString(" ")))
        val doc=AccountSources.seal("a",key,sources)
        assertNotEquals(doc,AccountSources.seal("a",key,sources))
        assertFalse(listOf("test-password","invalid","fakeuser",key,"test provider").any{doc.toString().contains(it,true)})
        assertEquals(sources,AccountSources.unseal("a",key,doc))
        assertTrue(runCatching {AccountSources.unseal("b",key,doc)}.isFailure)
        assertTrue(runCatching {AccountSources.unseal("a",AccountSources.generate(),doc)}.isFailure)
        assertTrue(runCatching {AccountSources.seal("a",key,listOf(guide,guide))}.isFailure)
    }

    @Test fun changesFromOtherTvDoNotResurrectDeletedSources(){
        val a=listOf(provider)
        assertEquals(listOf(provider,guide),AccountSources.merge(emptyList(),listOf(provider,guide),a))
        assertEquals(listOf(m3u,guide),AccountSources.merge(a,a+guide,listOf(m3u)))
        assertEquals(emptyList<Source>(),AccountSources.merge(a,emptyList(),a))
        assertEquals(emptyList<Source>(),AccountSources.merge(a,a,emptyList()))
        val changed=provider.copy(password="new")
        assertEquals(listOf(changed,guide),AccountSources.merge(a,a+guide,listOf(changed)))
    }

    @Test fun autoCleanProviderDecorations(){
        val options=DirectoryOptions()
        for((raw,name) in listOf(
            "US: ESPN HD" to "ESPN","UK| PRIME ᴿᴬᵂ ⁶⁰ᶠᵖˢ" to "PRIME",
            "USA Network HD" to "USA Network","OXYGEN WEST 4K" to "OXYGEN WEST",
            "HBO [FHD] H.265 60 FPS" to "HBO","ESPN2 HD" to "ESPN2",
            "BBC One +1" to "BBC One +1","HD Radio" to "HD Radio",
            "24/7 Crime" to "24/7 Crime","HD" to "HD","KING 5 (1080p)" to "KING 5","UK: BBC One UHD 3840P" to "BBC One"
        )){
            assertEquals(raw,name,options.channel(raw))
            assertEquals(raw,raw,options.copy(cleanChannels=false).channel(raw))
        }
        assertEquals("News",options.copy(words="Special").channel("News Special HD"))
    }

    @Test fun originalDensitiesRestored(){
        assertEquals(listOf(8,7,6),(0..2).map(::guideSlots))
        assertEquals(listOf(32,36,42),(0..2).map(::guideMinHeight))
    }

    @Test fun guideKeysAndReverseBrowsingRemainCorrectAtScale(){
        val lineup=List(50000){i->
            val stream=Stream("US: Test $i HD","US: NEWS HD",(i+1).toString(),"s$i",null,"https://example.org/$i")
            Channel("id$i",stream,setOf(stream.group),listOf(stream),null)
        }
        val rows=ChannelRows(Group("all","All",lineup),Choices())
        val filtered=rows.withoutListings()
        assertEquals(rows.size,filtered.size)
        assertEquals(49999,rows.numberIndex(50000))
        assertEquals(49999,filtered.position("id49999"))
        val start=System.nanoTime()
        for(i in rows.indices) {
            assertEquals(lineup[i].key,rows.rowKey(i))
            assertEquals(lineup[i].key,filtered.rowKey(i))
        }
        println("Two 50000-key sweeps with assertions, microseconds="+((System.nanoTime()-start)/1000))
        val first=rows[0]
        for(i in 1..100) assertEquals("Test $i",rows[i].name)
        assertSame(first,rows[0])
        assertEquals("id49999",rows.last().key)
        assertEquals("Test 0",rows[0].name)
    }

    @Test fun combineSixProfilesOnceAndRejectStaleSaves(){
        val local=mutableMapOf<Int,String>()
        val vault=mockk<ProtectedProfilePreferences>()
        every { vault.read(any(),true) } answers { local[firstArg<Int>()] }
        every { vault.write(any(),any()) } answers { local[firstArg<Int>()]=secondArg<String>() }
        local[1]=Json.encodeToString(listOf(provider,guide))
        local[3]=Json.encodeToString(listOf(guide))
        local[6]=Json.encodeToString(listOf(m3u))
        val start=AccountSources.open(vault)
        assertEquals(listOf(provider,guide,m3u),start.local)
        assertTrue(local.containsKey(0))
        val after=start.copy(local=listOf(guide))
        AccountSources.commit(vault,start,after)
        assertEquals(after,AccountSources.open(vault))
        assertTrue(runCatching{ AccountSources.commit(vault,start,SourceBook(listOf(provider))) }.isFailure)
        assertEquals(after,AccountSources.open(vault))
    }

    @Test fun unreadableStoreIsNotReplacedByEmptySources(){
        val vault=mockk<ProtectedProfilePreferences>()
        every { vault.read(0,true) } throws java.io.IOException("unavailable")
        assertTrue(runCatching {AccountSources.open(vault)}.isFailure)
        verify(exactly=0) {vault.write(any(),any())}
    }

    @Test fun tamperingWithEncryptedSourcesStopsImport(){
        val key=AccountSources.generate()
        val doc=AccountSources.seal("account",key,listOf(provider,m3u))
        val changed=doc.getValue("payload").jsonPrimitive.content.toCharArray()
        changed[20]=if(changed[20]=='A')'B' else 'A'
        val invalid=JsonObject(doc+("payload" to JsonPrimitive(changed.concatToString())))
        assertTrue(runCatching {AccountSources.unseal("account",key,invalid)}.isFailure)
    }
    @Test fun newDeviceRestoresWithoutAnyOtherTvAndKeepsEnvelopeOnEdit(){
        val first=SourceBook(listOf(provider,guide,m3u), code=AccountSources.generate())
        val noPeer:()->java.security.KeyPair={error("Unexpected device exchange")}
        val initial=SourceExchange.step("a",first,null,100L,noPeer)
        val envelope="3c".repeat(44)
        val doc=SourceExchange.attachKey(initial,null,envelope)!!
        assertFalse(doc.toString().contains(first.code))
        val second=SourceBook(emptyList(),code=first.code)
        val restored=SourceExchange.step("a",second,doc,200L,noPeer)
        assertEquals(first.local,restored.next!!.local)
        assertNull(SourceExchange.attachKey(restored,doc,envelope))
        val edit=SourceExchange.step("a",restored.next!!.copy(local=listOf(m3u)),doc,300L,noPeer)
        val changed=SourceExchange.attachKey(edit,doc,envelope)!!
        assertEquals(envelope,changed["accountKey"]!!.jsonPrimitive.content)
        assertEquals(listOf(m3u),SourceExchange.step("a",initial.next!!,changed,400L,noPeer).next!!.local)
        assertTrue(runCatching {SourceExchange.step("b",second,doc,200L,noPeer)}.isFailure)
        assertTrue(runCatching {SourceExchange.attachKey(initial,null,"wrong")}.isFailure)
    }

    @Test fun twoTvsExchangeWhenRecoveryServiceIsNotAvailable(){
        val sender=SourceBook(listOf(provider,guide),code=AccountSources.generate())
        val keys=java.security.KeyPairGenerator.getInstance("RSA").apply { initialize(2048) }.generateKeyPair()
        val initial=SourceExchange.step("owner",sender,null,10L){error("sender")}
        val receiver=SourceBook(listOf(m3u))
        val request=SourceExchange.step("owner",receiver,initial.write,20L){keys}
        assertNull(request.next)
        assertNull(SourceExchange.step("owner",receiver,request.write,25L){keys}.write)
        val reply=SourceExchange.step("owner",initial.next!!,request.write,30L){error("sender")}
        assertFalse(reply.write.toString().contains(sender.code))
        val done=SourceExchange.step("owner",receiver,reply.write,40L){keys}
        assertEquals(sender.local+m3u,done.next!!.local)
        val enabled=SourceExchange.attachKey(done,reply.write,"42".repeat(44))!!
        assertFalse(enabled.containsKey("delivery"))
        assertEquals(sender.local+m3u,AccountSources.unseal("owner",sender.code,enabled))
    }
}
