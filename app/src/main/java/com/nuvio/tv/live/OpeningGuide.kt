package com.nuvio.tv.live

import java.io.DataInputStream
import java.io.DataOutputStream

// An independently authenticated, bounded slice. Never use it as a complete
// playlist or as the source for editing channel order.
internal data class OpeningGuide(
    val groupKey: String, val title: String, val selection: String,
    val offset: Int, val total: Int, val rows: List<Channel>
) {
    fun asGroups(): List<Group> {
        val group = Group(groupKey, title, rows)
        return if (groupKey == "all") listOf(group) else listOf(group,Group("all","All channels",rows))
    }

    fun writeTo(out: DataOutputStream) = with(out) {
        writeUTF(groupKey); writeUTF(title); writeUTF(selection)
        writeInt(offset); writeInt(total); writeInt(-100-rows.size)
        for (row in rows) {
            writeUTF(row.key)
            writeInt(row.sources.size)
            row.sources.forEach { writeStream(it) }
            val station = row.station
            writeBoolean(station != null)
            if (station != null) {
                writeUTF(station.id); writeUTF(station.name); writeUTF(station.icon.orEmpty())
                writeInt(station.shows.size)
                for (s in station.shows) {
                    writeLong(s.start); writeLong(s.end); writeUTF(s.title)
                    writeUTF(s.episode); writeUTF(s.category); writeUTF(s.description); writeUTF(s.artwork); writeUTF(s.alternateArt)
                }
            }
        }
    }
    companion object {
        private const val SIZE = 25
        fun capture(group: Group, index: Int, now: Long): OpeningGuide {
            val offset = (index-SIZE/2).coerceIn(0,(group.rows.size-SIZE).coerceAtLeast(0))
            val rows = group.rows.subList(offset,minOf(offset+SIZE,group.rows.size)).map { row ->
                val station = row.station
                val shows = row.shows.asSequence().filter { it.end > windowStart(now) && it.start < now+6*HALF }.take(16).toList()
                row.copy(sources=row.sources.take(6),station=station?.copy(shows=shows))
            }
            return OpeningGuide(group.key,group.title,group.rows[index].key,offset,group.rows.size,rows)
        }
        fun readFrom(input: DataInputStream): OpeningGuide = with(input) {
            val key=readUTF(); val title=readUTF(); val selection=readUTF()
            val offset=readInt(); val total=readInt()
            // Preview 4 used a positive count, with no metadata fields.
            val marker=readInt()
            val rows=List(kotlin.math.abs(if(marker < -100) marker+100 else marker).also { require(it in 1..SIZE) }) {
                val id=readUTF()
                val streams=List(readInt().also { require(it in 1..6) }) { readStream() }
                val station=if (!readBoolean()) null else Station(readUTF(),readUTF(),readUTF().ifEmpty{null},
                    List(readInt().also { require(it in 0..16) }) {
                        Show(readLong(),readLong(),readUTF(),readUTF(),readUTF(),
                            if(marker<0)readUTF() else "", if(marker<0)readUTF() else "", if(marker < -100)readUTF() else "")
                    })
                Channel(id,streams.first(),streams.map { it.group }.toSet(),streams,station)
            }
            require(offset>=0 && offset<=total-rows.size && rows.any { it.key==selection })
            OpeningGuide(key,title,selection,offset,total,rows)
        }
    }
}
internal fun DataOutputStream.writeStream(s: Stream) {
    writeUTF(s.name);writeUTF(s.group);writeUTF(s.number);writeUTF(s.id)
    writeUTF(s.logo.orEmpty());writeUTF(s.url);writeUTF(s.alias)
    writeBoolean(s.archive != null)
    s.archive?.let { writeUTF(it.type); writeUTF(it.source.orEmpty()); writeInt(it.days) }
    writeInt(s.headers.size);s.headers.forEach { (k,v)-> writeUTF(k);writeUTF(v) }
}
internal fun DataInputStream.readStream():Stream {
    val name=readUTF();val group=readUTF();val number=readUTF();val id=readUTF()
    val logo=readUTF().ifEmpty { null };val url=readUTF();val alias=readUTF()
    val archive = if(readBoolean()) com.nuvio.tv.livetv.model.CatchupInfo(readUTF(), readUTF().ifBlank { null }, readInt()) else null
    val n=readInt().also { require(it in 0..8) }
    val headers=if(n==0) emptyMap() else buildMap { repeat(n){put(readUTF(),readUTF())} }
    return Stream(name,group,number,id,logo,url,alias,headers,archive)
}
