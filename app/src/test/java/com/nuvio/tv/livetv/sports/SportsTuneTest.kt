package com.nuvio.tv.livetv.sports

import com.nuvio.tv.live.*
import com.nuvio.tv.livetv.data.EpgDatabase
import com.nuvio.tv.livetv.model.LiveChannel
import com.nuvio.tv.livetv.model.EpgProgram
import org.junit.Assert.*
import org.junit.Test
import com.nuvio.tv.livetv.sports.probe.SportsProbeStatus
import com.nuvio.tv.livetv.sports.probe.SportsProbeResult
import com.nuvio.tv.livetv.sports.probe.sportsGameChannelRows

class SportsTuneTest {
    private val now=1800000000000L
    private fun channel(id:String)=LiveChannel(id,"test","Test",id,null,null,null,
        "sports","Sports",1,"https://test.invalid/"+id)
    private fun match(id:String)=ChannelMatch(channel(id),80,MatchReason.ChannelName,null,null,false)
    private fun side(id:String,name:String,full:String,abbr:String)=
        Side(TeamInfo("football/nfl",id,name,full,abbr,null,null,null,null),null,null,false,id=="26")
    private val game=SportsEvent("game","football/nfl",now-600000,true,GameState.LIVE,
        "San Francisco 49ers at Seattle Seahawks",null,null,
        side("25","49ers","San Francisco 49ers","SF"),side("26","Seahawks","Seattle Seahawks","SEA"))

    @Test fun seahawksMatchUsesLiveSeattleListing() {
        val db=EpgDatabase()
        fun listing(key:String,title:String):Channel {
            val stream=Stream(key,"Sports","1",key,null,"https://test.invalid/"+key)
            return Channel(key,stream,setOf("Sports"),listOf(stream),
                Station(key,key,null,listOf(Show(game.startMs,now+7200000L,title))))
        }
        db.replace(listOf(listing("KCPQ","NFL Football: San Francisco 49ers at Seattle Seahawks"),
            listing("Other","NFL Football: Detroit Lions at Green Bay Packers")))
        val input=SportsMatcher.Input(listOf(game),listOf(channel("Other"),channel("KCPQ")),
            emptyMap(),0L,SportsSettings(),now,requestedGames=setOf(game.id))
        val results=SportsMatcher(db,null,false,{},false).match(input).matches[game.id].orEmpty()
        assertEquals("KCPQ",SportsTune.ranked(results,now).firstOrNull()?.channel?.key)
    }

    @Test fun aFollowedTeamOutranksLeagueOnly() {
        val teams=listOf(FollowedTeam("football/nfl","26","Seahawks","SEA",null,null))
        assertTrue(SportsTune.favorite(game,SportsFollows(teams=teams)))
        assertFalse(SportsTune.favorite(game,SportsFollows(leagues=setOf("football/nfl"))))
        assertFalse(SportsSettings().autoSelectSource)
        assertEquals(SportsAutoplayMode.OFF,SportsSettings(gameAutoplayChoice=SportsAutoplayMode.OFF).gameAutoplay)
    }

    @Test fun pickCurrentOverExpiredOrDoubtfulWhileKeepingManualPicks() {
        val manual=match("pick").copy(score=150,how=MatchReason.YourPick)
        val current=match("local").copy(program=EpgProgram(now-10,now+10,game.title))
        val stale=match("stale").copy(program=EpgProgram(now-50,now,game.title))
        val network=match("network")
        val rows=listOf(network,stale,match("wrong").copy(doubtful=true),current,manual)
        assertEquals(listOf(manual,current,network),SportsTune.ranked(rows,now))
        assertEquals(5,rows.size)
    }

    @Test fun multiviewChoosesDistinctEligibleFeedsOrKeepsExistingSelection() {
        val first=match("one")
        val alias=match("alias").let { it.copy(channel=it.channel.copy(url=first.channel.url)) }
        val other=match("other")
        val all=listOf(first,alias,match("blocked"),other)
        val chosen=listOf(first.channel)
        fun resolve(id:String?)=all.firstOrNull { (id==null || it.channel.key==id) && id!="blocked" }?.channel
        assertEquals(other.channel,SportsTune.alternate(all,chosen,2,::resolve))
        assertNull(SportsTune.alternate(all.dropLast(1),chosen,2,::resolve))
        assertNull(SportsTune.alternate(all,chosen+other.channel,2,::resolve))
        assertEquals(listOf(first.channel),chosen)
    }

    private val nba=SportsEvent("nba1","basketball/nba",now-6_000_000,true,GameState.LIVE,
        "San Antonio Spurs at New York Knicks",null,null,
        side("24","Spurs","San Antonio Spurs","SAS"),side("18","Knicks","New York Knicks","NYK"),
        broadcasts=listOf("ABC"))
    private fun showing(title:String)=EpgProgram(now-7_000_000,now+1_200_000,title)
    private fun feed(key:String,title:String)=match(key).copy(
        program=showing(title),how=MatchReason.Guide(title),score=95)

    @Test fun liveGameOverNextPpvEvenWhenPpvWasPlayingIn4k() {
        val next=match("Next | Spurs vs. Knicks | all | 25-12-2026").copy(quality="4K")
        val old=feed("Jake Paul vs. Cedric Doumbe","Next | Spurs vs. Knicks | all | 25-12-2026")
        val sky=feed("Sky Sports Main Event (Backup)","Live NBA: Spurs @ Knicks")
        val other=feed("Sky Sports +","Live NBA: Spurs @ Knicks")
        val checks=mapOf(next.channel.key to SportsProbeResult(SportsProbeStatus.WORKING,height=2160))
        val rows=sportsGameChannelRows(listOf(next,old,sky,other).map { listOf(it) },checks,true,true)
        val guide=mapOf(next.channel.key to showing("NO EVENT STREAMING"))
        val result=SportsTune.ranked(rows.flatten(),now,nba,guide,checks,next.channel.key)
        assertEquals(setOf(sky,other),result.toSet())
        assertEquals(4,rows.size)
    }

    @Test fun actualMatcherSelectsCurrentBroadcastOverInactiveEventChannel() {
        val db=EpgDatabase()
        val next="Next | Spurs vs. Knicks | all | 25-12-2026"
        val sky="Sky Sports Main Event (Backup)"
        fun listing(key:String,title:String):Channel {
            val stream=Stream(key,"Sports","1",key,null,"https://test.invalid/"+key.hashCode())
            return Channel(key,stream,setOf("Sports"),listOf(stream),
                Station(key,key,null,listOf(Show(nba.startMs,now+1200000L,title))))
        }
        db.replace(listOf(listing(next,"NO EVENT STREAMING"),listing(sky,"Live NBA: Spurs @ Knicks")))
        val input=SportsMatcher.Input(listOf(nba),listOf(channel(next),channel(sky)),
            emptyMap(),0L,SportsSettings(),now,requestedGames=setOf(nba.id))
        val results=SportsMatcher(db,null,false,{},false).match(input).matches[nba.id].orEmpty()
        val guide=db.currentProgramsAt(now,listOf(next,sky))
        assertEquals(sky,SportsTune.ranked(results,now,nba,guide).firstOrNull()?.channel?.key)
    }

    @Test fun liveGuideSupersedesCachedChannelAndDoesNotPromoteDifferentGames() {
        val abc=match("ABC").copy(score=70,how=MatchReason.ListedByEspn("ABC"))
        val wrong=feed("4K PPV","Live NBA: Spurs @ Knicks")
        val guide=mapOf("ABC" to showing("Live NBA: San Antonio Spurs at New York Knicks"),
            "4K PPV" to showing("NBA: Lakers vs Celtics"))
        assertEquals(listOf(abc),SportsTune.ranked(listOf(wrong,abc),now,nba,guide,previous="4K PPV"))
    }

    @Test fun workingFeedBeatsEqualUnknownAndUnavailableSourcesAreManualOnly() {
        val choices=listOf("A","B","C","D").map { feed(it,"Live NBA: Spurs @ Knicks") }
        val checks=mapOf("B" to SportsProbeResult(SportsProbeStatus.UNAVAILABLE),
            "C" to SportsProbeResult(SportsProbeStatus.WORKING,failedOver=true),
            "D" to SportsProbeResult(SportsProbeStatus.WORKING))
        assertEquals(listOf("D","A"),SportsTune.ranked(choices,now,nba,checks=checks,previous="A").map{it.channel.key})
    }

    @Test fun noAutomaticPickForOnlyUpcomingReplayOrEmptyFeeds() {
        val items=listOf("Next | Spurs vs Knicks","Upcoming: Spurs vs Knicks","NBA Highlights: Spurs vs Knicks",
            "No event streaming","Channel not found","Offline","Replay: Spurs at Knicks").map { feed("PPV",it) }
        assertTrue(SportsTune.ranked(items,now,nba).isEmpty())
        assertTrue(SportsTune.ranked(listOf(match("Next | Spurs vs. Knicks")),now,nba).isEmpty())
    }

    @Test fun manualAndAutomaticPreferencesRoundTrip() {
        assertFalse(SportsSettings.fromJson("{}").autoSelectSource)
        for(mode in SportsAutoplayMode.entries) {
            val result=SportsSettings.fromJson(SportsSettings(gameAutoplayChoice=mode).toJson())
            assertEquals(mode,result.gameAutoplay)
            assertEquals(mode!=SportsAutoplayMode.OFF,result.autoSelectSource)
        }
    }
}
