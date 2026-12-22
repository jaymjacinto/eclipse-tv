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
