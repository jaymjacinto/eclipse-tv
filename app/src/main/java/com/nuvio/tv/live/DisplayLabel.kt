package com.nuvio.tv.live

// Only presentation. Keep every original string for matching, identities and imports.
private val feedPrefix = Regex("""(?i)^\s*(?:US|USA|UK|GB|CA|DE|FR|IT|ES|AU|NZ|PH|MX|IN|NL|BR|PT|JP|KR|CS)\s*[:|]+\s*""")
private val rawSuffix = Regex("""(?i)\s+RAW(?:\s+\d{2,3}\s*FPS)?$""")
private val decorations = Regex("""^#+\s*|\s*#+$""")
internal fun displayLabel(raw:String, group:Boolean=false):String {
    val label = raw.replace(decorations,"").replaceFirst(feedPrefix,"").trim()
    return (if(group) label.replace(rawSuffix,"").trim() else label).ifBlank { raw }
}
internal fun minutesRemaining(end:Long,now:Long):Long = (end-now).coerceAtLeast(0L).let {
    it / MINUTE + if(it % MINUTE == 0L) 0 else 1
}

// Require separators at the edge. Preserve numbers, +1, East/West and bare
// words at the start of a station name, such as HD Radio or USA Network.
private const val qualityTag="""(?:FULL[ -]?HD|FHD|UHD|HD|SD|[48]K|RAW|VIP|HEVC|AVC|H\.?26[45]|HDR10|HDR|(?:480|576|720|1080|1440|2160|3840|4320|7680)[ip]|(?:24|25|30|50|60|120)\s*FPS)"""
private val tailTag=Regex("""(?i)(?:[\s|:•·/]+|\s*[-–—]\s+|\s*[(\[|{])[(\[|{ ]*$qualityTag[\s)\]|}]*$""")
private val headTag=Regex("""(?i)^(?:[(\[|{]\s*$qualityTag\s*[)\]|}]\s*|$qualityTag\s*[:|•]+\s*)""")
private val raisedTag=Regex("""[ᴴᴰᵁᶠᴿᴬᵂᵖˢ⁰¹²³⁴⁵⁶⁷⁸⁹]+""")
internal fun automaticLabel(raw:String,group:Boolean=false):String {
    val folded=if(raw.any{it.code>127}) raisedTag.replace(raw) {
        java.text.Normalizer.normalize(it.value,java.text.Normalizer.Form.NFKC)
    } else raw
    var label=displayLabel(folded,group)
    for(pass in 1..8){
        val next=label.replaceFirst(headTag,"").replaceFirst(tailTag,"").trim()
        if(next.isEmpty() || next==label) break
        label=next
    }
    return com.nuvio.tv.livetv.model.ChannelNameEditor.autoClean(label).ifBlank {raw}
}
