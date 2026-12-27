package com.nuvio.tv.livetv.sports

import com.nuvio.tv.livetv.model.LiveChannel
import com.nuvio.tv.livetv.model.EpgProgram
import com.nuvio.tv.livetv.sports.probe.SportsProbeResult
import com.nuvio.tv.livetv.sports.probe.SportsProbeStatus
import com.nuvio.tv.livetv.sports.probe.probeHealthRank

internal object SportsTune {
    // This runs inside schedule sort comparisons. Avoid constructing a list for every comparison.
    fun favorite(event: SportsEvent, follows: SportsFollows): Boolean =
        follows.teams.isNotEmpty() && (
            follows.followsTeam(event.leagueId, event.away?.team?.id) ||
                follows.followsTeam(event.leagueId, event.home?.team?.id)
        )

    // A provider can leave the previous event in the station name for hours.
    // Use the guide for this minute first. Metadata and resolution only break ties.
    private val placeholder = Regex(
        """(?i)\b(no (?:live )?(?:event|game|match|stream)s?|channel not found|offline|off air|coming soon|stand ?by|event ended|no signal|not broadcasting)\b|^(?:up\s+next|next|upcoming|starts? at|starting soon)\b"""
    )
    private val liveLabel=Regex("""(?i)\b(live|en vivo|en direct|ao vivo)\b""")
    private val replay = Regex("""(?i)\b(replay|rerun|encore|highlights?|condensed|classic games?|post[ -]?game)\b""")
    private val opponent = Regex("""(?i)(?:\s+(?:vs?\.?|versus|at)\s+|\s*@\s*)""")
    private val punctuation = Regex("""[^\p{L}\p{N}]+""")
    private fun words(text:String) = " "+text.lowercase().replace(punctuation," ").trim()+" "
    private fun inactive(text:String):Boolean {
        val title=text.trimStart { !it.isLetterOrDigit() }
        return placeholder.containsMatchIn(title) || replay.containsMatchIn(title) ||
            title.split('|').any { placeholder.containsMatchIn(it.trim()) }
    }

    private data class Candidate(val match:ChannelMatch, val tier:Int, val health:Int, val saved:Boolean)

    // Preserve explicit game choices and user sorting within equally reliable matches.
    // Rejected feeds stay visible in the manual picker.
    fun ranked(matches:List<ChannelMatch>, now:Long=System.currentTimeMillis(),
               event:SportsEvent?=null, guide:Map<String,EpgProgram?> = emptyMap(),
               checks:Map<String,SportsProbeResult> = emptyMap(), previous:String?=null):List<ChannelMatch> {
        val teams = event?.sides.orEmpty().map { side ->
            val team=side.team
            listOf(team.name,team.fullName,team.abbr).filter { it.length>=3 }.map(::words).distinct()
        }
        fun both(title:String):Boolean {
            if(teams.size!=2)return false
            val text=words(title)
            return teams.all { names -> names.any { it in text } }
        }
        return matches.mapNotNull { m ->
            val key=m.channel.key
            val check=checks[key]
            if(m.channel.url.isBlank() || check?.failedOver==true ||
                check?.status==SportsProbeStatus.UNAVAILABLE || check?.status==SportsProbeStatus.PROTECTED)
                return@mapNotNull null
            val current=guide[key]?.takeIf { it.isLive(now) } ?: m.program?.takeIf { it.isLive(now) }
            val title=current?.let { it.title+" "+it.episode.orEmpty() }.orEmpty()
            val exact=both(title)
            val manual=m.how==MatchReason.YourPick
            if(current!=null && inactive(title))return@mapNotNull null
            if(!exact && (inactive(m.channel.name) || (current==null && inactive(m.cachedGuideTitle.orEmpty()))))
                return@mapNotNull null
            if(!exact && !manual && (m.doubtful || (m.program!=null && !m.program.isLive(now))))
                return@mapNotNull null
            if(!exact && teams.size==2 && opponent.containsMatchIn(title) &&
                (m.how !is MatchReason.Guide || m.program?.title!=current?.title || !m.sure))
                return@mapNotNull null
            val tier=when {
                manual -> 0
                exact && liveLabel.containsMatchIn(title) -> 1
                exact -> 2
                current!=null && m.sure && m.how is MatchReason.Guide &&
                    m.program?.title==current.title -> 3
                current!=null && event!=null && !SportsMatcher.couldBeGame(event,current) &&
                    title.isNotBlank() -> return@mapNotNull null
                current!=null && m.sure -> 4
                SportsChannelSort.isPicked(m) -> 5
                m.sure -> 6
                else -> 7
            }
            Candidate(m,tier,probeHealthRank(check),key==previous)
        }.sortedWith(compareBy<Candidate>{it.tier}.thenBy{it.health}.thenByDescending{it.saved})
            .map { it.match }
    }

    fun alternate(matches:List<ChannelMatch>, selected:Collection<LiveChannel>, limit:Int,
                  resolve:(String?)->LiveChannel?):LiveChannel? {
        if(selected.size>=limit)return null
        resolve(null)?.takeIf { canAddTile(selected,it,limit) }?.let { return it }
        return ranked(matches).firstNotNullOfOrNull { m ->
            resolve(m.channel.key)?.takeIf { canAddTile(selected,it,limit) }
        }
    }
}
