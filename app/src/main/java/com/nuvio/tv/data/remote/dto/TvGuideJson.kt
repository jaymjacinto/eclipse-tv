package com.nuvio.tv.data.remote.dto

import com.squareup.moshi.JsonAdapter
import com.squareup.moshi.JsonReader
import com.squareup.moshi.JsonReader.Token
import com.squareup.moshi.JsonWriter

// Read just the guide fields. Some TV catalogs mix ordinary videos and
// scheduled programs. An object-valued thumbnail or a malformed entry should
// not cause Retrofit to drop the other channels on a page.
internal object TvGuideJson : JsonAdapter<TvGuideResponseDto>() {
    private fun JsonReader.scalar(): String? = when (peek()) {
        Token.NUMBER, Token.STRING -> nextString()
        else -> { skipValue(); null }
    }

    private inline fun <T> JsonReader.items(read: JsonReader.() -> T): List<T> {
        if (peek() != Token.BEGIN_ARRAY) {
            skipValue()
            return emptyList()
        }
        val values = ArrayList<T>()
        beginArray()
        while (hasNext()) {
            if (peek() == Token.BEGIN_OBJECT) values.add(read()) else skipValue()
        }
        endArray()
        return values
    }

    private fun JsonReader.program(): TvProgrammeDto {
        var start: String? = null
        var end: String? = null
        var title: String? = null
        var name: String? = null
        var overview: String? = null
        var thumbnail: String? = null
        beginObject()
        while (hasNext()) when (nextName()) {
            "startTime" -> start = scalar()
            "endTime" -> end = scalar()
            "title" -> title = scalar()
            "name" -> name = scalar()
            "description", "overview" -> overview = scalar() ?: overview
            "thumbnail" -> thumbnail = scalar()
            else -> skipValue()
        }
        endObject()
        return TvProgrammeDto(start, end, title, name, overview, thumbnail = thumbnail)
    }

    private fun JsonReader.row(): TvGuideRowDto {
        var id: String? = null
        var videos: List<TvProgrammeDto>? = null
        beginObject()
        while (hasNext()) when (nextName()) {
            "id" -> id = scalar()
            "videos" -> videos = items { program() }
            else -> skipValue()
        }
        endObject()
        return TvGuideRowDto(id = id, videos = videos)
    }

    override fun fromJson(reader: JsonReader): TvGuideResponseDto = with(reader) {
        var detailed: List<TvGuideRowDto>? = null
        var metas: List<TvGuideRowDto>? = null
        var meta: TvGuideRowDto? = null
        beginObject()
        while (hasNext()) when (nextName()) {
            "metasDetailed" -> detailed = items { row() }
            "metas" -> metas = items { row() }
            "meta" -> if (peek() == Token.BEGIN_OBJECT) meta = row() else skipValue()
            else -> skipValue()
        }
        endObject()
        TvGuideResponseDto(detailed, metas, meta)
    }

    override fun toJson(writer: JsonWriter, value: TvGuideResponseDto?) =
        throw UnsupportedOperationException("Read-only TV guide response")
}
