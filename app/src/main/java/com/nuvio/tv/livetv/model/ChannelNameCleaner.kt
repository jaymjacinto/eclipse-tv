// Nuvio + IPTV 1.2.0, homelessbrian and contributors, GPL-3.0. See LIVE-TV-PORT.md.
package com.nuvio.tv.livetv.model

/**
 * Automatic channel-name cleanup (Settings > Live TV > Channel names > Automatic cleanup).
 *
 * Providers put a country or language label in front of or behind a channel's name: "NL: Ziggo Sport",
 * "|UK| Sky Sports", "[FR] Canal+", "ESPN (US)", "Sky Sports | UK", "★ DE ★ Sky", "Netherlands | Ziggo",
 * "ESPN US HD". This takes that label off and leaves the name. It only ever touches the very start or
 * very end of a name, and only when the label is a country/language code or a country name that is
 * set apart by a bracket or a separator (or, for codes that can never be a word, a plain space at the
 * end). So "US Open", "Italia 1", "France 24", "Canal+ Info", "Discovery" and "Sky Sports News" never
 * change, and a name is never emptied: if nothing real would be left, it is kept as it was.
 *
 * Pure Kotlin with no Android in it.
 */
internal object ChannelNameCleaner {

    // ISO 3166 alpha-2 codes, plus the language codes providers use as tags (EN, AR, ZH...).
    private val CODES_2 = listOf(
        "US", "UK", "GB", "CA", "AU", "NZ", "IE", "FR", "DE", "NL", "BE", "LU", "CH", "AT", "ES", "PT", "IT", "PL", "CZ",
        "SK", "HU", "RO", "BG", "GR", "TR", "RU", "UA", "RS", "HR", "SI", "BA", "MK", "AL", "ME", "LT", "LV", "EE", "FI",
        "SE", "NO", "DK", "IS", "IL", "AE", "SA", "EG", "MA", "DZ", "TN", "ZA", "NG", "KE", "IN", "PK", "BD", "LK", "NP",
        "CN", "JP", "KR", "TW", "HK", "SG", "MY", "TH", "VN", "ID", "PH", "BR", "AR", "MX", "CL", "CO", "PE", "VE", "UY",
        "AF", "IR", "IQ", "SY", "LB", "JO", "KW", "QA", "BH", "OM", "YE", "LY", "ET", "GH", "CM", "SN", "CI",
        "EN", "ZH", "HI", "UR", "FA", "EL", "CS", "SV", "DA", "NB", "SQ", "SR", "BS", "HY", "KA", "AZ", "KZ", "UZ",
        "EU", "LAT", "INT",
    )

    // ISO 3166 alpha-3 and the common sports-provider abbreviations.
    private val CODES_3 = listOf(
        "USA", "GBR", "GER", "DEU", "NED", "NLD", "BEL", "FRA", "ESP", "POR", "PRT", "ITA", "SWE", "NOR", "DEN", "DNK",
        "FIN", "POL", "TUR", "GRE", "GRC", "RUS", "CAN", "AUS", "BRA", "MEX", "ARG", "IND", "AUT", "SUI", "CHE", "IRL",
        "NZL", "ROU", "BGR", "HUN", "CZE", "SVK", "SRB", "HRV", "SVN", "ALB", "UKR", "ISR", "ARE", "SAU", "EGY", "MAR",
        "DZA", "TUN", "QAT", "KWT", "PAK", "CHN", "JPN", "KOR", "THA", "VNM", "IDN", "PHL", "MYS", "SGP", "COL", "CHL",
        "PER", "URU", "VEN", "ZAF", "NGA", "KEN", "IRN", "IRQ", "LBN", "JOR", "LUX", "ISL", "EST", "LVA", "LTU",
    )

    /** Countries and languages written out, only removed when set apart by a separator or brackets. */
    private val NAMES = listOf(
        "United States", "United Kingdom", "Great Britain", "Netherlands", "Nederland", "Holland", "Dutch", "Belgium",
        "Belgie", "Belgique", "Germany", "Deutschland", "German", "France", "French", "Francais", "Spain", "Espana",
        "Spanish", "Italy", "Italian", "Italiano", "Portugal", "Portuguese", "Poland", "Polska", "Polish", "Turkey",
        "Turkiye", "Turkish", "Greece", "Greek", "Russia", "Russian", "Arabic", "Arab", "Britain", "England", "Scotland",
        "Wales", "Ireland", "Canada", "Australia", "New Zealand", "Sweden", "Swedish", "Norway", "Norwegian", "Denmark",
        "Danish", "Finland", "Finnish", "Switzerland", "Austria", "Albania", "Albanian", "Romania", "Romanian",
        "Bulgaria", "Bulgarian", "Serbia", "Serbian", "Croatia", "Croatian", "Slovenia", "Hungary", "Hungarian",
        "Czech", "Slovakia", "Ukraine", "Ukrainian", "Israel", "Brazil", "Brasil", "Mexico", "Argentina", "Latino",
        "Latin America", "India", "Indian", "Pakistan", "Algeria", "Morocco", "Tunisia", "Egypt", "Saudi Arabia",
        "Qatar", "Emirates", "Africa", "Italia", "English", "USA", "UK",
    )

    /** Codes that are never a real word of a channel name: a plain space before them at the end is enough. */
    private val BARE_SAFE = setOf(
        "US", "UK", "GB", "CA", "AU", "NZ", "IE", "FR", "DE", "NL", "BE", "LU", "CH", "ES", "PT", "PL", "CZ", "SK", "HU",
        "RO", "BG", "GR", "TR", "RU", "UA", "USA", "GER", "NED", "FRA", "GBR", "DEU", "NLD", "ESP", "ITA", "POR", "PRT",
    )

    /** Codes that are also common words: never matched in lower or mixed case ("in", "it", "no", "me", "at"...). */
    private val WORDS = setOf("IN", "IT", "NO", "ME", "AT", "IS", "AL", "BE", "ID", "SI", "EL", "HI", "DA", "AR", "SV", "CO", "MA", "AZ", "KA", "SD", "OM", "PE", "ET", "CS")

    private const val OPEN = """[\[({｛【「《〔<]"""
    private const val CLOSE = """[\])}｝】」》〕>]"""
    /** Separators providers put between a label and the name. */
    private const val SEP = """[:|｜➤►»/·•★☆✦✧✪●◉~*]"""
    /** Decorations around a label ("★ NL ★"). */
    private const val DECOR = """[★☆✦✧✪●◉◆◇▪■□▶~*•·]"""
    private const val QUALITY = """(?:HD|FHD|UHD|SD|4K|8K|HEVC|H\.?26[45]|RAW|50FPS|60FPS|FPS|ᴴᴰ|ᶠᴴᴰ|ᵁᴴᴰ)"""

    private class Patterns(
        val prefixes: List<Regex>,
        val suffixes: List<Regex>,
        val bareSuffix: Regex,
        val beforeQuality: List<Regex>,
        val precheck: Regex,
    )

    private val p: Patterns by lazy {
        // Upper-case-only alternation (for bare/loose forms) and the case-insensitive one for delimited forms.
        val all = (CODES_3 + CODES_2).distinct().sortedByDescending { it.length }.joinToString("|")
        val safeAny = (CODES_3 + CODES_2.filter { it.uppercase() !in WORDS }).distinct().sortedByDescending { it.length }.joinToString("|")
        val names = NAMES.sortedByDescending { it.length }.joinToString("|") { Regex.escape(it) }
        val bare = BARE_SAFE.toList().sortedByDescending { it.length }.joinToString("|")
        // A label is a code (upper case always; any case when it is not also a word) or a country name (any case).
        val label = "(?:(?-i:$all)|(?i:$safeAny)|(?i:$names))"
        Patterns(
            prefixes = listOf(
                // "[NL] ESPN", "(NL) ESPN", "|NL| ESPN", "【NL】 ESPN", "<NL> ESPN", "[NL] - ESPN"
                Regex("""^\s*$OPEN\s*$label\s*$CLOSE\s*(?:$SEP+\s*|[-–—]+\s+)?"""),
                // "|NL| ESPN", "★NL★ ESPN"
                Regex("""^\s*$DECOR*\s*[|｜]\s*$label\s*[|｜]\s*$DECOR*\s*(?:[-–—]+\s+)?"""),
                Regex("""^\s*$DECOR+\s*$label\s*$DECOR+\s*(?:[-–—]+\s+)?"""),
                // "NL: ESPN", "NL | ESPN", "NL ➤ ESPN", "NL - ESPN", "NL :: ESPN" (a dash needs spaces: "US-Open" stays)
                Regex("""^\s*$label\s*(?:$SEP+|\s[-–—]+)\s+"""),
                // "NL:ESPN", "NL|ESPN"
                Regex("""^\s*$label$SEP+(?=\S)"""),
            ),
            suffixes = listOf(
                // "ESPN (NL)", "ESPN [NL]", "ESPN 【NL】"
                Regex("""\s*$OPEN\s*$label\s*$CLOSE\s*$"""),
                // "ESPN | NL", "ESPN - NL", "ESPN ➤ NL", "ESPN: NL", "ESPN |NL|"
                Regex("""\s*(?:$SEP+|\s[-–—]+)\s*$label\s*$SEP*\s*$"""),
                Regex("""\s*$DECOR+\s*$label\s*$DECOR*\s*$"""),
            ),
            // "ESPN NL": only for codes that are never a real word, and only in capitals.
            bareSuffix = Regex("""\s+(?-i:$bare)\s*$"""),
            // "ESPN US HD", "ESPN (NL) FHD", "ESPN | NL FHD": the label sits before a quality tag, which stays.
            beforeQuality = listOf(
                Regex("""\s*(?:$SEP+|\s[-–—]+)\s*$label(?=(?:\s+$QUALITY)+\s*$)"""),
                Regex("""\s*$OPEN\s*$label\s*$CLOSE(?=(?:\s+$QUALITY)+\s*$)"""),
                Regex("""\s+(?-i:$bare)(?=(?:\s+$QUALITY)+\s*$)"""),
            ),
            // Cheap test so the many names without any label cost almost nothing.
            precheck = Regex("""(?:(?<![\p{L}\p{N}])(?:$all|(?i:$names))(?![\p{L}\p{N}]))|(?i:\b(?:$safeAny)\b)"""),
        )
    }

    fun clean(name: String): String {
        if (name.length < 3) return name
        val t = name.trim()
        val pt = p
        if (!pt.precheck.containsMatchIn(t)) return name
        var out = t
        var guard = 0
        var changed = true
        while (changed && guard++ < 4) {
            changed = false
            for (r in pt.prefixes) {
                val c = r.replaceFirst(out, "").trim()
                if (c != out && hasRealName(c)) { out = c; changed = true }
            }
            for (r in pt.suffixes) {
                val c = r.replaceFirst(out, "").trim()
                if (c != out && hasRealName(c)) { out = c; changed = true }
            }
            for (r in pt.beforeQuality) {
                val c = r.replaceFirst(out, "").trim()
                if (c != out && hasRealName(c)) { out = c; changed = true }
            }
            val bareCut = pt.bareSuffix.replaceFirst(out, "").trim()
            if (bareCut != out && hasRealName(bareCut) && bareCut.length >= 3) { out = bareCut; changed = true }
        }
        return if (out == t) name else out
    }

    /** True when [s] still holds a real name: at least two letters or digits. */
    private fun hasRealName(s: String): Boolean = s.count { it.isLetterOrDigit() } >= 2
}

internal object ChannelNameEditor {

    fun terms(raw: String): List<String> =
        raw.split(',').map { it.trim() }.filter { it.isNotEmpty() }.distinct().sortedByDescending { it.length }

    /** The prefix / suffix / suffix-check patterns for one term, built once and reused. */
    private class Compiled(val prefix: Regex, val suffix: Regex, val suffixCheck: Regex)

    @Volatile private var compiledFor: List<String> = emptyList()
    @Volatile private var compiled: List<Compiled> = emptyList()
    @Volatile private var lowerFor: List<String> = emptyList()
    @Volatile private var lowerTerms: List<String> = emptyList()

    private fun lowered(terms: List<String>): List<String> {
        if (terms == lowerFor) return lowerTerms
        val l = terms.map { it.lowercase() }
        lowerTerms = l
        lowerFor = terms
        return l
    }

    /**
     * Whether any term sits at the very start or end of the name (ignoring brackets and spaces),
     * the only places it can be removed from. Simply containing a term isn't enough: "us" is in
     * "Music" and "Discovery", "hd" and "sd" in plenty of words, which sent nearly every channel
     * through all the patterns and made channel lists with these terms slow to load.
     */
    private fun atEdge(lower: String, terms: List<String>): Boolean {
        // Providers wrap names in all sorts of symbols ("US ➤ ESPN", "★ UK | Sky", "|US| ESPN"),
        // so look past any leading or trailing symbols, not just brackets.
        val start = lower.trimStart { !it.isLetterOrDigit() }
        val end = lower.trimEnd { !it.isLetterOrDigit() }
        val rawStart = lower.trimStart()
        val rawEnd = lower.trimEnd()
        return terms.any { t ->
            start.startsWith(t) || end.endsWith(t) || rawStart.startsWith(t) || rawEnd.endsWith(t)
        }
    }

    private fun compile(terms: List<String>): List<Compiled> {
        if (terms == compiledFor) return compiled
        val list = terms.map { t ->
            val q = Regex.escape(t)
            val opts = setOf(RegexOption.IGNORE_CASE)
            // A plain ASCII word or number must stand alone ("HD" is not the end of "XHD", "4K"
            // is not the start of "4KIDS"). Tags written in special letters (ᴴᴰ) can be stuck on.
            val ascii = t.all { it.code < 128 && it.isLetterOrDigit() }
            val before = if (ascii) """(?<![\p{L}\p{N}])""" else ""
            val after = if (ascii) """(?![\p{L}\p{N}])""" else ""
            // Prefix: "USA: ESPN", "[USA] ESPN", "|US| ESPN", "USA - ESPN", "US ➤ ESPN". A plain
            // word needs a symbol after it (closing bracket, colon, bar, arrow...), so "USA"
            // never eats "USA Network".
            val prefix = if (t.all { it.isLetter() }) {
                Regex(
                    """^[^\p{L}\p{N}]*$q\s*[^\p{L}\p{N}\s(\[{<][^\p{L}\p{N}(\[{<]*""",
                    opts
                )
            } else {
                Regex("""^[^\p{L}\p{N}]*$q$after[^\p{L}\p{N}(\[{<]*""", opts)
            }
            // Suffix: "ESPN HD", "ESPN (US)", "ESPN | FHD", "ESPN 24/7", "ESPN ➤ US"
            Compiled(
                prefix,
                Regex("""[^\p{L}\p{N}+&)\]}]*$before$q[^\p{L}\p{N}]*$""", opts),
                Regex("""$before$q[^\p{L}\p{N}]*$""", opts)
            )
        }
        compiled = list
        compiledFor = terms
        return list
    }

    /**
     * Terms a playlist uses as a prefix with just a space after it ("USA ESPN", "USA CNN"): five
     * or more of its channels start that way. Then the space alone counts as the separator.
     * Otherwise it doesn't, so a lone "USA Network" keeps its name.
     */
    fun spacePrefixes(names: Collection<String>, terms: List<String>): Set<String> {
        val words = terms.filter { t -> t.all { it.isLetter() } }.map { it.lowercase() }
        if (words.isEmpty()) return emptySet()
        val counts = HashMap<String, Int>()
        for (n in names) {
            val l = n.trimStart { !it.isLetterOrDigit() }.lowercase()
            for (w in words) {
                if (l.length > w.length + 1 && l[w.length] == ' ' && l.startsWith(w)) {
                    counts[w] = (counts[w] ?: 0) + 1
                }
            }
        }
        return counts.filterValues { it >= 5 }.keys
    }

    @Synchronized fun clean(name: String, terms: List<String>, spacePrefixes: Set<String> = emptySet()): String {
        if (terms.isEmpty()) return name
        var start = name.trim()
        // A playlist-wide "USA " prefix: off once ("USA USA Network" keeps "USA Network").
        if (spacePrefixes.isNotEmpty()) {
            val body = start.trimStart { !it.isLetterOrDigit() }
            val l = body.lowercase()
            spacePrefixes.firstOrNull { l.startsWith("$it ") }?.let { w ->
                val rest = body.substring(w.length).trim()
                if (rest.isNotBlank()) start = rest
            }
        }
        // Fast path: most names have none of the terms at either end, so skip the patterns.
        val lowerTerms = lowered(terms)
        if (!atEdge(start.lowercase(), lowerTerms)) return start
        val patterns = compile(terms)
        var out = start
        var changed = true
        var guard = 0
        while (changed && guard++ < 6) {
            // Nothing left at either end to remove: done.
            if (guard > 1 && !atEdge(out.lowercase(), lowerTerms)) break
            changed = false
            for (c in patterns) {
                val p = c.prefix.replace(out, "").trim()
                if (p != out && p.isNotBlank()) { out = p; changed = true }
                if (c.suffixCheck.containsMatchIn(out)) {
                    val sfx = c.suffix.replace(out, "").trim()
                    if (sfx != out && sfx.isNotBlank()) { out = sfx; changed = true }
                }
            }
        }
        return out
    }


    // ---------------------------------------------------------------- automatic cleanup

    /**
     * Automatic channel name cleanup: takes the country or language label a provider puts at the start
     * or the end of a name off ("NL: Ziggo Sport", "|UK| Sky Sports", "ESPN (US)", "ESPN US HD") and
     * leaves everything else alone. See [ChannelNameCleaner] for the rules and what it never touches.
     */
    fun autoClean(name: String): String = ChannelNameCleaner.clean(name)

    /** Common ones, for "Add common prefixes and suffixes". */
    const val COMMON = "USA, US, UK, CA, AU, 24/7, FHD, HD, SD, UHD, 4K, HEVC, RAW, VIP, ᴴᴰ, ᵁᴴᴰ, ᶠᴴᴰ"
}
