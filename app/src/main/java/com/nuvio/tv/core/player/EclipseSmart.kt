package com.nuvio.tv.core.player

import com.nuvio.tv.domain.model.Stream

internal object EclipseSmart {
    @Volatile var flags: Set<String> = emptySet()
    private lateinit var prefs: android.content.SharedPreferences
    @Volatile var maxGB = 0
    @Volatile var audio = "Any"
    @Volatile private var lastGood:String? = null
    @Volatile private var display4k = false
    @Volatile private var displayDv = false
    @Volatile private var displayHdr = false
    fun played(name:String?) {
        if ("Remember source" !in flags || name.isNullOrBlank() || lastGood == name) return
        lastGood = name
        prefs.edit().putString("lastGood",name).apply()
    }
    fun load(context: android.content.Context) {
        prefs = context.getSharedPreferences("eclipse_rows",0)
        maxGB = prefs.getInt("maxGB",0)
        audio = prefs.getString("audioHint","Any") ?: "Any"
        lastGood = prefs.getString("lastGood",null)
        runCatching {
            val display = context.getSystemService(android.hardware.display.DisplayManager::class.java)
                ?.getDisplay(android.view.Display.DEFAULT_DISPLAY)
            display4k = display?.supportedModes?.any { it.physicalWidth >= 3840 } == true
            if (android.os.Build.VERSION.SDK_INT >= 24) {
                val types = display?.hdrCapabilities?.supportedHdrTypes ?: intArrayOf()
                displayHdr = types.isNotEmpty()
                displayDv = android.view.Display.HdrCapabilities.HDR_TYPE_DOLBY_VISION in types
            }
        }
        flags = context.getSharedPreferences("eclipse_rows",0).getStringSet("smart",emptySet()).orEmpty().toSet()
    }
    private val dv = Regex("""\b(dv|dovi|dolby[ ._-]*vision)\b""")
    private val cam = Regex("""\b(cam|camrip|hdcam|telesync|hdts)\b""")
    private val hevc = Regex("""\b(hevc|x265|h[.]?265)\b""")
    private val uhd = Regex("""\b(4k|2160p?|uhd)\b""")
    fun rank(input:List<Stream>):List<Stream> {
        val f = flags
        val limit = maxGB
        val language = audio
        if (f.isEmpty() && limit == 0 && language == "Any") return input
        return input.mapNotNull { s ->
            val label = listOfNotNull(s.name,s.quality,s.title,s.description,s.behaviorHints?.filename).joinToString(" ").lowercase()
            if (("Skip CAM" in f && cam.containsMatchIn(label)) ||
                ("Skip DV" in f && dv.containsMatchIn(label)) ||
                ("Skip HEVC" in f && hevc.containsMatchIn(label))) return@mapNotNull null
            if (limit > 0 && (s.behaviorHints?.videoSize ?: 0L) > limit * 1000000000L) return@mapNotNull null
            var score = 0
            if ("Match TV" in f) {
                if (uhd.containsMatchIn(label)) score += if (display4k) 5 else -15
                if (dv.containsMatchIn(label)) score += if (displayDv) 3 else -15
                if ("hdr" in label) score += if (displayHdr) 2 else -15
            }
            if ("Remember source" in f && lastGood == s.addonName) score += 2
            if (language != "Any" && language.lowercase() in label) score += 12
            if ("4K" in f && uhd.containsMatchIn(label)) score += 8
            if ("Dolby Vision" in f && dv.containsMatchIn(label)) score += 4
            if ("HDR" in f && "hdr" in label) score += 2
            if ("Atmos" in f && "atmos" in label) score++
            s to score
        }.sortedByDescending { it.second }.map { it.first }
    }
}
