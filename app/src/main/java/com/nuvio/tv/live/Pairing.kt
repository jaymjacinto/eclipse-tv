package com.nuvio.tv.live

import fi.iki.elonen.NanoHTTPD
import java.util.UUID
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow

// Keep submissions local and uncommitted until approved on TV. The HTTP
// threads and the TV share one lock, including the transition into saving.
internal class PhoneBatch(private val existing: List<Source>) {
    private val drafts = MutableStateFlow<List<Source>>(emptyList())
    val pending = drafts.asStateFlow()
    private var accepting = true
    private var saving = false

    @Synchronized fun offer(source: Source): String {
        if (!accepting || saving) return "Session closed or saving. Check the TV."
        val list = drafts.value
        if (source in existing || source in list) return "That source is already on the TV or waiting for review."
        if (list.size + existing.size >= AccountSources.LIMIT) return "Source limit reached. Review sources on the TV."
        if (!source.valid()) return "Check your source details."
        drafts.value = list + source
        return "Sent to TV. Add another here, then select Save all on your TV."
    }
    @Synchronized fun revise(original: Source, replacement: Source?): Boolean {
        val list = drafts.value
        if (saving || original !in list) return false
        if (replacement != null && (!replacement.valid() || replacement in existing ||
                    (original != replacement && replacement in list))) return false
        drafts.value = if (replacement == null) list - original else list.map { if (it == original) replacement else it }
        return true
    }
    @Synchronized fun beginSave(reviewed: List<Source>): Boolean {
        if (saving || reviewed.isEmpty() || reviewed != drafts.value) return false
        saving = true
        return true
    }
    @Synchronized fun retry() { saving = false }
    @Synchronized fun stopReceiving() { accepting = false }
}

internal class Pairing(private val ip:String, device:String="Eclipse TV", private val batch: PhoneBatch,
                       private val clock: () -> Long = System::nanoTime) : NanoHTTPD(ip,0) {
    private val path="/"+UUID.randomUUID()
    private val nonce=UUID.randomUUID().toString().replace("-","")
    private val expires=clock()+300_000_000_000L
    val url get()="http://$ip:$listeningPort$path"
    private val model=device.take(54).replace("&","&amp;").replace("<","&lt;").replace(">","&gt;")
    override fun serve(s:IHTTPSession):Response {
        fun reply(body:String,html:Boolean=false)=newFixedLengthResponse(Response.Status.OK,
            if(html) "text/html; charset=utf-8" else "text/plain; charset=utf-8",body).apply {
            closeConnection(true)
            addHeader("Cache-Control","no-store")
            addHeader("Content-Security-Policy","default-src 'none'; style-src 'unsafe-inline'; script-src 'nonce-$nonce'; connect-src 'self'; form-action 'self'; frame-ancestors 'none'; base-uri 'none'")
            addHeader("Referrer-Policy","no-referrer")
        }
        if (s.uri!=path || s.headers["host"]!="$ip:$listeningPort" || clock() >= expires)
            return reply("Scan a new code on your TV.")
        if (s.method==Method.GET) return reply(page,true)
        if (s.method!=Method.POST || s.headers["content-length"]?.toIntOrNull() !in 1..48000 ||
            s.headers["transfer-encoding"]!=null ||
            s.headers["content-type"]?.substringBefore(';')!="application/x-www-form-urlencoded")
            return reply("Invalid request.")
        return try {
            val bytes=ByteArray(s.headers.getValue("content-length").toInt())
            java.io.DataInputStream(s.inputStream).readFully(bytes)
            val fields=bytes.toString(Charsets.UTF_8).split('&').associate {
                it.substringBefore('=') to java.net.URLDecoder.decode(it.substringAfter('='),"UTF-8")
            }
            fun get(name:String)=fields[name].orEmpty().trim()
            val kind=get("kind")
            val xtream=kind=="xtream"
            val src=Source(get("label"),get("address"),if(xtream) get("user") else "",
                if(xtream) fields["pass"].orEmpty() else "",if(kind=="guide") "" else get("epg"),
                kind=="guide",get("agent")).cleaned()
            if(kind !in setOf("xtream","guide","playlist") || !src.valid() || xtream && !src.xtream)
                reply("Check your server address, sign-in fields and links.")
            else if (clock() >= expires) reply("Session expired. Review any sent sources on the TV.")
            else reply(batch.offer(src))
        } catch (_:Exception) { reply("Unable to read form.") }
    }

    private val page="""
<!doctype html><html lang="en"><head><meta charset="utf-8">
<meta name="viewport" content="width=device-width,initial-scale=1,viewport-fit=cover">
<title>Eclipse · Live TV</title>
<style>
*{box-sizing:border-box}body{margin:0;background:#0e0e13;color:#f5f5f8;font:16px/1.42 system-ui,sans-serif;color-scheme:dark}
main{max-width:492px;margin:auto;padding:clamp(26px,6vh,64px) 20px calc(24px + env(safe-area-inset-bottom))}
header{text-align:center;margin-bottom:21px}.brand{display:flex;align-items:center;justify-content:center;gap:9px;font-size:23px;font-weight:800;letter-spacing:3px}
.brand b{font-size:19px;letter-spacing:-.5px;color:#ffd27a;font-weight:650}
.moon{border-radius:50%;width:30px;height:30px;box-shadow:inset 6px -3px #ffd27a;color:#ffd27a;font-size:17px}
.link{display:inline-flex;align-items:center;gap:8px;max-width:100%;overflow-wrap:anywhere;border-radius:40px;background:#191920;border:1px solid #2c2c37;font-size:13px;color:#cacbd3;padding:6px 13px;margin-top:17px}
.link:before{content:"";width:8px;height:8px;border-radius:50%;background:#78d7a3;flex:none}
h1{font-size:25px;letter-spacing:-.8px;margin:0}p{font-size:15px;margin:5px 0 19px;color:#adaeb9}
.tabs{background:#191920;border-radius:15px;display:flex;padding:4px;gap:3px;margin-bottom:16px}
button,input{font:inherit;border:0;border-radius:11px;width:100%;min-height:48px}button{cursor:pointer}
.tabs button{font-size:14px;background:none;color:#b6b7c1;min-height:43px;font-weight:550}
.tabs button[aria-pressed=true]{color:white;background:#31313d;box-shadow:0 1px 4px #0003}
label{display:block;margin:0 0 14px;font-size:14px;font-weight:600;color:#e1e1e8}small{font-weight:400;font-size:14px;color:#aaaab6}
input{font-size:16px;font-weight:400;margin-top:6px;padding:11px 13px;background:#19191f;border:1px solid #353540;color:white}
:focus-visible{outline:2px solid #ffd27a;outline-offset:1px}input::placeholder{color:#92929f}
#send{margin:5px 0 12px;background:#f6f6f9;color:#101015;font-weight:700;font-size:17px;height:52px}button:disabled{opacity:.6}
.passbox{position:relative}.passbox input{padding-right:66px}.passbox button{position:absolute;right:0;bottom:0;width:63px;background:none;color:#ffd27a;font-size:13px}
footer{text-align:center;font-size:12px;color:#999aa6;margin-top:8px}#result{color:#ffd27a;font-size:15px;margin-bottom:10px}
[hidden]{display:none!important}
</style></head><body><main>
<header><div class="brand"><span class="moon" aria-hidden="true">✦</span>ECLIPSE <b>Live TV</b></div>
<div class="link">Connected to $model</div></header>
<h1 id="title">Add to your TV</h1><p id="hint">Send one or more sources. When finished, select Save all on your TV.</p>
<form autocomplete="off" method="post" id="setup">
<div class="tabs" role="group" aria-label="Source type">
<button type="button" data-kind="playlist" aria-pressed="true">M3U link</button>
<button type="button" data-kind="xtream" aria-pressed="false">Xtream</button>
<button type="button" data-kind="guide" aria-pressed="false">EPG only</button></div>
<input type="hidden" name="kind" value="playlist">
<label>Name <small>(optional)</small><input name="label" maxlength="48" placeholder="My provider"></label>
<label><span id="addressLabel">Playlist link</span><input name="address" type="url" inputmode="url" autocapitalize="none" spellcheck="false" required maxlength="4096" placeholder="https://example.com/playlist.m3u"></label>
<div id="login" hidden>
<label>Username<input name="user" autocapitalize="none" spellcheck="false" autocorrect="off" disabled maxlength="4096"></label>
<label for="pass">Password</label><div class="passbox" style="margin:-14px 0 14px"><input type="password" id="pass" name="pass" autocomplete="off" maxlength="4096" disabled><button id="show" type="button">Show</button></div></div>
<label>User agent <small>(optional)</small><input name="agent" maxlength="256" autocapitalize="none" spellcheck="false" placeholder="Leave empty for default"></label>
<label id="extra">EPG link <small>(optional)</small><input name="epg" type="url" maxlength="4096" autocapitalize="none" spellcheck="false" placeholder="https://example.com/epg.xml.gz"></label>
<div role="status" id="result"></div><button id="send" type="submit">Send to TV</button></form>
<footer>Use only on trusted Wi-Fi. This local HTTP form is unencrypted and expires in five minutes or when closed on TV.</footer>
<script nonce="$nonce">
const el=id=>document.getElementById(id),form=el('setup'),f=form.elements,addresses={};
const buttons=document.querySelectorAll('[data-kind]');
function hidePassword(){f.pass.type='password';el('show').textContent='Show'}
buttons.forEach(b=>b.onclick=()=>{
 if(el('send').disabled)return;
 const k=b.dataset.kind,x=k==='xtream',g=k==='guide';
 addresses[f.kind.value]=f.address.value; f.kind.value=k;
 buttons.forEach(t=>t.setAttribute('aria-pressed',String(t===b)));
 el('login').hidden=!x;el('extra').hidden=g;f.epg.disabled=g;
 [f.user,f.pass].forEach(t=>{t.disabled=!x;t.required=x});hidePassword();
 el('addressLabel').textContent=x?'Server URL':g?'EPG link':'Playlist link';
 f.address.type=x?'text':'url';f.address.value=addresses[k]||'';
 f.address.placeholder=x?'https://server.example:8080':g?f.epg.placeholder:'https://example.com/playlist.m3u';
 el('result').textContent='';
});
el('show').onclick=()=>{if(f.pass.type==='text') hidePassword();else{f.pass.type='text';el('show').textContent='Hide'}};
form.onsubmit=async e=>{
 e.preventDefault();if(el('send').disabled)return;
 const data=new URLSearchParams(new FormData(form));
 el('send').disabled=true;Array.from(f).forEach(t=>{if(!t.disabled){t.disabled=true;t.dataset.sending='1'}});
 el('result').textContent='Sending…';
 const controller=new AbortController(),timer=setTimeout(()=>controller.abort(),12000);
 try {
 const response=await fetch(location.href,{method:'POST',body:data,cache:'no-store',credentials:'omit',signal:controller.signal});
 const text=await response.text();
 if(text.startsWith('Sent to TV.')){
   for(const key of Object.keys(addresses))delete addresses[key];
   for(const key of ['label','address','user','pass','epg','agent'])f[key].value='';
   hidePassword();el('send').textContent='Send another to TV';
   el('title').textContent='Add another source';el('hint').textContent=text;
   window.scrollTo(0,0);
 }
 el('result').textContent=text || 'Check the list on your TV before retrying.';
 }catch{el('result').textContent='Check the list on your TV. Retry if missing, or reopen phone setup if expired.'}
 finally{clearTimeout(timer);Array.from(f).forEach(t=>{if(t.dataset.sending){t.disabled=false;delete t.dataset.sending}});el('send').disabled=false}
};
</script></main></body></html>
    """.trimIndent()
}
