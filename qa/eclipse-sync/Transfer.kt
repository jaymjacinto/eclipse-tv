package com.nuvio.tv
import kotlinx.coroutines.*

private fun EclipseStyle.review() = SyncReview(checkNotNull(cloudCopy),snapshot(),parts())
internal suspend fun transferChecks() {
    val account=AuthManager("fixture")
    val profiles=ProfileManager(1)
    val remote=Postgrest()
    val engine=EclipseCloud(account,profiles,remote)
    fun tv()=EclipseStyle(1,account.currentUserId)
    val a=tv()
    val b=tv().also { it.tvCode="DEC123" }
    val key=1 to "eclipse_tv_2"
    val row=styleId("Movie list")
    val all=mapOf("accent" to "2","gradient_collections" to "6","gradient_collections_tint" to "1",
        "gradient_profiles" to "7","art_style" to "3","art_banner" to "5","art_poster" to "2",
        "home_$row" to "Large","@films" to "Extra","shape_$row" to "1",
        "collection_banner" to "0","layout" to "CUSTOM","format_$row" to "BANNER","size_$row" to "SMALL",
        "nav_style" to "0","nav_opacity" to "38","introMotion" to "true")
    a.prefs.data.putAll(all)
    b.prefs.data.putAll(mapOf("accent" to "1","gradient_collections" to "5","view_idle" to "0"))
    engine.inspect(a)
    check(remote.store.isEmpty() && a.cloudCopy!!.available.isEmpty())
    engine.sync(a,SyncAction.UPLOAD,a.review())
    check(a.verified && a.snapshot()==all && a.message.startsWith("Saved"))
    val initial=remote.store.toMap()
    engine.inspect(b)
    check(b.snapshot()["accent"]=="1" && b.cloudCopy!!.sender==a.tvCode && b.cloudCopy!!.code==a.cloudCopy!!.code)
    engine.sync(b,SyncAction.RESTORE,b.review())
    check(b.verified && b.snapshot()==all && b.refreshes==1 && b.message.startsWith("Applied"))
    val restart=EclipseStyle(1,account.currentUserId,b.prefs)
    engine.inspect(restart)
    engine.sync(restart,SyncAction.RESTORE,restart.review())
    check(restart.verified && restart.snapshot()==all && restart.message.startsWith("Already matched"))
    check(initial==remote.store && remote.pushes==1)
    println("Main TV -> upstairs TV, 17 values, all four categories, removals, sender, copy, restart, no-op and read-only restore passed")
    val partial=tv()
    partial.prefs.data.putAll(mapOf("accent" to "4","gradient_collections" to "5","_sync_COLORS" to false))
    engine.inspect(partial)
    engine.sync(partial,SyncAction.RESTORE,partial.review())
    check(partial.snapshot()["accent"]=="4" && partial.snapshot()["art_style"]=="3")
    partial.prefs.data["nav_style"]="3"
    engine.sync(partial,SyncAction.UPLOAD,partial.review())
    check(decodeStyle(remote.store.getValue(key).settingsJson)[SyncPart.COLORS]==all.group(SyncPart.COLORS))
    remote.store[key]=SupabaseProfileSettingsBlob(1,encodeStyle(mapOf(SyncPart.HOME to emptyMap())),"new")
    val incomplete=tv()
    incomplete.prefs.data["accent"]="1"
    engine.inspect(incomplete)
    check(incomplete.cloudCopy!!.sender==null && incomplete.message.contains("no backup"))
    engine.sync(incomplete,SyncAction.RESTORE,incomplete.review())
    check(incomplete.snapshot()["accent"]=="1" && incomplete.message.contains("No backup for Colors"))
    remote.store.clear()
    engine.inspect(incomplete)
    engine.sync(incomplete,SyncAction.RESTORE,incomplete.review())
    check(!incomplete.verified && incomplete.message.startsWith("No backup") && incomplete.snapshot()["accent"]=="1")
    println("Disabled categories, missing colors, empty categories, stale source and absent backup passed")
    remote.store.putAll(initial)
    val stale=tv()
    engine.inspect(stale)
    val early=stale.review()
    remote.store[key]=initial.getValue(key).copy(updatedAt="changed")
    for(op in SyncAction.entries){
        engine.sync(stale,op,early)
        check(!stale.verified && stale.message.contains("Refresh") && stale.snapshot().isEmpty())
    }
    remote.store.putAll(initial)
    val late=stale.run { engine.inspect(this); review() }
    stale.prefs.data["accent"]="3"
    engine.sync(stale,SyncAction.UPLOAD,late)
    check(!stale.verified && remote.store==initial)
    remote.beforePush={remote.store[key]=initial.getValue(key).copy(updatedAt="other")}
    engine.sync(stale,SyncAction.UPLOAD)
    check(!stale.verified && remote.store[key]?.updatedAt=="other")
    remote.beforePush=null
    remote.store.putAll(initial)
    remote.drop=true
    engine.sync(stale,SyncAction.UPLOAD)
    check(!stale.verified && "_last" !in stale.prefs.data && stale.message.contains("could not be verified"))
    remote.drop=false
    check(remote.store==initial)
    println("Stale reviews for three actions, concurrent update during write and dropped upload passed")
    val failed=tv()
    failed.prefs.dropped="accent"
    engine.sync(failed,SyncAction.RESTORE)
    check(!failed.verified && "_baseline" !in failed.prefs.data && failed.message.contains("Colors"))
    failed.prefs.dropped=null
    failed.prefs.disk=false
    engine.sync(failed,SyncAction.RESTORE)
    check(!failed.verified && "_last" !in failed.prefs.data && failed.message.contains("Could not verify"))
    failed.prefs.disk=true
    engine.inspect(failed)
    engine.sync(failed,SyncAction.RESTORE,failed.review())
    check(failed.verified && failed.snapshot()==all)
    val expired=tv()
    remote.hook={remote.hook=null;error("expired")}
    engine.sync(expired,SyncAction.RESTORE)
    check(account.retries==1 && expired.verified && expired.snapshot()==all)
    remote.hook={error("offline")}
    engine.inspect(expired)
    check(!expired.verified && expired.cloudCopy==null && expired.snapshot()==all)
    remote.hook=null
    remote.rejectSender=true
    engine.inspect(expired)
    check(expired.cloudCopy!!.sender==null)
    expired.prefs.data["accent"]="4"
    engine.sync(expired,SyncAction.UPLOAD,expired.review())
    check(expired.verified)
    remote.rejectSender=false
    val noSender=tv()
    engine.inspect(noSender)
    check(noSender.cloudCopy!!.sender==null)
    check(remote.calls.none{it.second=="tv"})
    println("Dropped local accent, disk failure, recovery, session refresh, offline read, unavailable sender and namespace isolation passed")
    for (i in 0..4) for (scene in 0..8) {
        a.prefs.data["accent"]=i.toString()
        a.prefs.data["gradient_collections"]=scene.toString()
        a.prefs.data["nav_style"]=(scene%4).toString()
        a.prefs.data["art_style"]=i.toString()
        engine.sync(a,SyncAction.UPLOAD)
        engine.inspect(b)
        engine.sync(b,SyncAction.RESTORE,b.review())
        check(b.verified && b.snapshot()==a.snapshot())
    }
    println("45 two-TV round trips across five accent values, nine backgrounds, four navigation and five Home modes passed")
}
