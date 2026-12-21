package com.nuvio.tv
import kotlinx.coroutines.*
import kotlinx.serialization.json.*

internal class AuthManager(var currentUserId:String) { var retries=0; fun refreshSessionIfJwtExpired(e:Exception):Boolean { if(e.message!="expired")return false; retries++;return true } }
internal class Value<T>(var value:T)
internal class ProfileManager(id:Int) {
 val activeProfileId=Value(id)
 val activeProfileReady=Value(true)
 val profiles=listOf<Int>()
 companion object { const val MAX_PROFILES=6 }
}
internal class Prefs {
 var disk=true;var dropped:String?=null
 val data=mutableMapOf<String,Any>()
 fun getString(name:String,def:String?) = data[name] as? String ?: def
 fun getBoolean(name:String,def:Boolean) = data[name] as? Boolean ?: def
 fun edit()=Edit(this)
}
internal class Edit(val prefs:Prefs){
 val staged=mutableMapOf<String,Any?>()
 fun remove(k:String)=apply { staged[k]=null }
 fun putString(k:String,v:String)=apply { staged[k]=v }
 fun putLong(k:String,v:Long)=apply { staged[k]=v }
 fun putBoolean(k:String,v:Boolean)=apply { staged[k]=v }
 fun commit():Boolean {apply();return prefs.disk}
 fun apply(){for((k,v) in staged){ if(k==prefs.dropped)continue; if(v==null)prefs.data.remove(k) else prefs.data[k]=v }}
}
internal class EclipseStyle(val id:Int,val account:String?,val prefs:Prefs=Prefs()) {
 var cloudCopy:StyleCopy?=null; var tvCode="ABA123";var refreshes=0;fun refreshAppearance(){refreshes++}
 var busy=false
 var verified=false
 var changed=0
 var message=""
 var applyingCloud=false
 fun enabled()=false
 fun parts()=SyncPart.entries.filter { prefs.getBoolean("_sync_$it",true) }
 fun snapshot()=prefs.data.filterKeys{!it.startsWith("_")}.mapValues{it.value.toString()}
 fun set(edit:Edit,k:String,v:String) { check(StyleRules.valid(k,v));edit.putString(k,v) }
}
internal data class SupabaseProfileSettingsBlob(val profileId:Int,val settingsJson:JsonObject,val updatedAt:String?)
internal class Response(val items:List<SupabaseProfileSettingsBlob>) {
 inline fun <reified T> decodeList()=items.filterIsInstance<T>()
}
internal class Postgrest {
 val store=mutableMapOf<Pair<Int,String>,SupabaseProfileSettingsBlob>()
 var pushes=0
 var drop=false; var rejectSender=false; var beforePush:(()->Unit)?=null
 var hook:(()->Unit)?=null
 val calls=mutableListOf<Pair<Int,String>>()
 fun rpc(method:String,obj:JsonObject):Response {
  val platform=obj.getValue("p_platform").jsonPrimitive.content
  val id=obj.getValue("p_profile_id").jsonPrimitive.int
  val key=id to platform
  calls.add(key)
  if(platform=="eclipse_tv_2_sender" && rejectSender) error("unavailable")
  if (method=="sync_push_profile_settings_blob_guarded") beforePush?.invoke()
  val old=store[key]
  if(method=="sync_pull_profile_settings_blob"){
   hook?.invoke()
   return Response(listOfNotNull(old))
  }
  check(method=="sync_push_profile_settings_blob_guarded" && platform in listOf("eclipse_tv_2","eclipse_tv_2_sender"))
  check(obj["p_expected_updated_at"]?.jsonPrimitive?.contentOrNull==old?.updatedAt)
  if(platform=="eclipse_tv_2") pushes++
  if(drop) return Response(emptyList())
  store[key]=SupabaseProfileSettingsBlob(id,obj.getValue("p_settings_json").jsonObject,"new-$pushes")
  return Response(emptyList())
 }
}
fun main()=runBlocking {
 val owner=AuthManager("test-account")
 val profile=ProfileManager(1)
 val network=Postgrest()
 val service=EclipseCloud(owner,profile,network)
 for(i in 1..6) network.store[i to "eclipse_tv"]=SupabaseProfileSettingsBlob(i,encodeStyle(mapOf(SyncPart.COLORS to mapOf("accent" to "${(i-1)%5}"),SyncPart.HOME to mapOf("@films" to "Cinematic"))),"old")
 val original=network.store.toMap()
 for(i in 1..6){
  profile.activeProfileId.value=i
  val s=EclipseStyle(i,owner.currentUserId)
  service.sync(s,SyncAction.RESTORE)
  check(network.pushes==i-1 && s.snapshot()["accent"]=="${(i-1)%5}" && s.snapshot()["@films"]=="Cinematic")
  s.prefs.data["art_style"]="3"
  service.sync(EclipseStyle(i,s.account,s.prefs))
  check(network.pushes==i)
  val next=EclipseStyle(i,s.account)
  service.sync(next,SyncAction.RESTORE)
  check(next.snapshot()==s.snapshot())
  check(original.all{(k,v)->network.store[k]==v})
 }
 val switched=EclipseStyle(6,owner.currentUserId)
 network.hook={ profile.activeProfileId.value=2 }
 service.sync(switched,SyncAction.RESTORE)
 check(switched.snapshot().isEmpty() && network.pushes==6)
 profile.activeProfileId.value=6
 network.hook={switched.changed++}
 service.sync(switched,SyncAction.RESTORE)
 check(switched.snapshot().isEmpty() && network.pushes==6)
 network.hook={owner.currentUserId="another-account"}
 service.sync(switched,SyncAction.RESTORE)
 check(switched.snapshot().isEmpty() && network.pushes==6)
 println("Simulated RPC passed for 6 distinct profiles, read-only old snapshots, restart with edits, new TV restore, and profile, account and local edit races")
 transferChecks()
}
