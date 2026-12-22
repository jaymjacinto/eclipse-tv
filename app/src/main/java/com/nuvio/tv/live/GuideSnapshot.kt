package com.nuvio.tv.live

import java.io.DataInputStream
import java.io.DataOutputStream

// Store an image URL once per guide. Repeated shows can otherwise multiply
// the downloaded artwork budget on disk and on each cold start.
internal fun DataOutputStream.writeStationGuide(stations:List<Station>){
    writeInt(-3)
    writeInt(stations.size)
    val art=HashMap<String,Int>()
    fun ref(url:String){
        if(url.isEmpty()){writeInt(0);return}
        val index=art[url]
        if(index!=null)writeInt(index)
        else {
            art[url]=art.size+1
            writeInt(-1)
            writeUTF(url)
        }
    }
    for(s in stations){
        writeUTF(s.id);writeUTF(s.name);writeUTF(s.icon.orEmpty());writeInt(s.shows.size)
        for(item in s.shows){
            writeLong(item.start);writeLong(item.end);writeUTF(item.title)
            writeUTF(item.episode);writeUTF(item.category);writeUTF(item.description)
            ref(item.artwork);ref(item.alternateArt)
        }
    }
}

internal fun DataInputStream.readStationGuide():List<Station>{
    var remaining=155000
    val marker=readInt()
    val count=(if(marker in -3..-2)readInt() else marker).also { require(it in 0..215000) }
    val links=ArrayList<String>()
    fun ref():String=when(val index=readInt()) {
        0 -> ""
        -1 -> readUTF().also {require(it.length<=4096 && links.size<155000);links.add(it)}
        else -> links[index-1]
    }
    return List(count){
        val id=readUTF()
        val name=readUTF()
        val icon=readUTF().ifBlank { null }
        val n=readInt().also { require(it in 0..remaining) }
        remaining-=n
        Station(id,name,icon,List(n) {
            Show(readLong(),readLong(),readUTF(),readUTF(),readUTF(),
                if(marker<0)readUTF() else "",
                when(marker){ -3->ref(); -2->readUTF(); else->"" },
                if(marker == -3)ref() else "")
        })
    }
}
