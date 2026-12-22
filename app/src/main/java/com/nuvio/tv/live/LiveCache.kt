package com.nuvio.tv.live

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import java.io.*
import java.security.KeyStore
import java.security.MessageDigest
import javax.crypto.*
import javax.crypto.spec.GCMParameterSpec
import kotlinx.coroutines.*
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

// Each source has its own snapshot. Provider credentials can occur in logos and
// stream URLs, so even temporary SQLite journals contain only encrypted pages.
internal class LiveCache(context:Context, profile:String) {
    private val file=File(context.noBackupFilesDir,"live-$profile.db")
    private val alias="eclipse.guide.$profile"
    private val key by lazy {
        val store=KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        store.getKey(alias,null) as? SecretKey ?: KeyGenerator.getInstance("AES","AndroidKeyStore").run {
            init(KeyGenParameterSpec.Builder(alias,KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM).setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE).build())
            generateKey()
        }
    }
    private fun open()=SQLiteDatabase.openOrCreateDatabase(file,null).apply {
        execSQL("CREATE TABLE IF NOT EXISTS pages (feed TEXT, seq INTEGER, stamp INTEGER, data BLOB NOT NULL, PRIMARY KEY(feed,seq))")
    }
    private fun cipher(mode:Int,iv:ByteArray?,aad:String)=Cipher.getInstance("AES/GCM/NoPadding").apply {
        if(iv==null) init(mode,key) else init(mode,key,GCMParameterSpec(128,iv))
        updateAAD(aad.toByteArray())
    }
    private val gate=Mutex()
    private suspend fun <T> io(block: (Job)->T):T? = withContext(Dispatchers.IO) {
        try { gate.withLock { block(currentCoroutineContext().job) } }
        catch(e:CancellationException){ throw e }
        catch(_:Exception){ null } // Corrupt, locked or evicted data is a cache miss.
    }
    private suspend fun write(feed:String,encode:DataOutputStream.()->Unit) = io { job ->
        open().use { db ->
            db.beginTransaction()
            try {
                db.delete("pages","feed=?",arrayOf(feed))
                val stamp=System.currentTimeMillis()
                db.compileStatement("INSERT INTO pages VALUES(?,?,?,?)").use { stmt ->
                    val sink=object:OutputStream(){
                        var seq=0
                        override fun write(b:Int) = error("Only buffered writes")
                        override fun write(b:ByteArray,off:Int,len:Int) {
                            job.ensureActive()
                            require(seq<512)
                            val c=cipher(Cipher.ENCRYPT_MODE,null,"$feed/$seq/$stamp")
                            stmt.bindString(1,feed);stmt.bindLong(2,seq++.toLong());stmt.bindLong(3,stamp)
                            stmt.bindBlob(4,c.iv+c.doFinal(b,off,len));stmt.executeInsert()
                        }
                    }
                    DataOutputStream(BufferedOutputStream(sink,192*1024)).use { out ->
                        out.encode(); out.writeInt(0x45434c33)
                    }
                }
                job.ensureActive()
                db.setTransactionSuccessful()
            } finally { db.endTransaction() }
        }
    }
    private suspend fun <T> read(feed:String,decode:DataInputStream.()->T)=io { job ->
        open().use { db ->
            db.rawQuery("SELECT seq,stamp,data FROM pages WHERE feed=? ORDER BY seq",arrayOf(feed)).use { cur ->
                var seq=0
                var stamp=0L
                val pages=object:java.util.Enumeration<InputStream>{
                    var pending=false
                    override fun hasMoreElements():Boolean {
                        if(!pending) pending=cur.moveToNext()
                        return pending
                    }
                    override fun nextElement():InputStream {
                        job.ensureActive()
                        require(hasMoreElements() && cur.getInt(0)==seq)
                        pending=false
                        if(seq==0) stamp=cur.getLong(1)
                        require(stamp==cur.getLong(1) && System.currentTimeMillis()-stamp in 0L..7*DAY)
                        val blob=cur.getBlob(2)
                        val c=cipher(Cipher.DECRYPT_MODE,blob.copyOf(12),"$feed/$seq/$stamp")
                        seq++
                        return ByteArrayInputStream(c.doFinal(blob,12,blob.size-12))
                    }
                }
                DataInputStream(BufferedInputStream(SequenceInputStream(pages),32768)).use { input ->
                    val value=input.decode()
                    require(input.readInt()==0x45434c33 && input.read()==-1)
                    stamp to value
                }
            }
        }
    }
    suspend fun prune(keep:Set<String>)=io {
        if(file.exists()) open().use { db ->
            val dead=mutableListOf<String>()
            db.rawQuery("SELECT DISTINCT feed FROM pages",null).use { c ->
                while(c.moveToNext()) if(c.getString(0) !in keep) dead.add(c.getString(0))
            }
            dead.forEach { db.delete("pages","feed=?",arrayOf(it)) }
        }
    }
    private fun DataInputStream.count(max:Int)=readInt().also { require(it in 0..max) }
    suspend fun saveList(id:String,list:Playlist)=write(id) {
        writeInt(list.guides.size); list.guides.forEach { writeUTF(it) }
        writeInt(list.streams.size)
        for(s in list.streams) {
            writeUTF(s.name);writeUTF(s.group);writeUTF(s.number);writeUTF(s.id)
            writeUTF(s.logo.orEmpty());writeUTF(s.url);writeUTF(s.alias)
            writeInt(s.headers.size);s.headers.forEach { (k,v)-> writeUTF(k);writeUTF(v) }
        }
    }
    suspend fun loadList(id:String)=read(id) {
        val guides=List(count(6)){ readUTF() }
        Playlist(List(count(120000)){
            Stream(readUTF(),readUTF(),readUTF(),readUTF(),readUTF().ifEmpty { null },readUTF(),readUTF(),
                readHeaders())
        },guides).also { require(it.streams.isNotEmpty()) }
    }
    private fun DataInputStream.readHeaders():Map<String,String> {
        val n=count(8)
        if(n==0) return emptyMap()
        val headers=mutableMapOf<String,String>()
        repeat(n){headers[readUTF()]=readUTF()}
        return headers
    }
    suspend fun saveGuide(id:String,stations:List<Station>)=write(id){
        writeInt(stations.size)
        stations.forEach { s ->
            writeUTF(s.id);writeUTF(s.name);writeUTF(s.icon.orEmpty());writeInt(s.shows.size)
            s.shows.forEach { writeLong(it.start);writeLong(it.end);writeUTF(it.title);writeUTF(it.episode);writeUTF(it.category) }
        }
    }
    suspend fun loadGuide(id:String)=read(id){
        var remaining=155000
        List(count(215000)){
            Station(readUTF(),readUTF(),readUTF().ifEmpty { null },List(count(remaining)){
                remaining--
                Show(readLong(),readLong(),readUTF(),readUTF(),readUTF())
            })
        }
    }
}
internal fun feedId(vararg values:String):String {
    val md=MessageDigest.getInstance("SHA-256")
    for (s in values) { md.update(s.length.toString().toByteArray());md.update(58.toByte());md.update(s.toByteArray()) }
    return android.util.Base64.encodeToString(md.digest(),android.util.Base64.NO_WRAP)
}
