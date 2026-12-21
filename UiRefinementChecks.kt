package com.nuvio.tv

import com.nuvio.tv.ui.screens.home.*
import com.nuvio.tv.ui.screens.collection.*
import kotlin.math.abs

fun main(){
    for(h in listOf(1080,2160)){
        // The old 55% cap clipped the bottom edge of a focused Extra large series row.
        val density = h / 540f
        for (preset in CinemaSize.entries) {
            val height = 189f * .84f * 1.08f * preset.factor
            val viewport = homeRowViewportDp(540f, height, false)
            check(viewport * density >= (height + 62f) * density)
            check(540f - viewport >= 216f)
            if (preset != CinemaSize.Extra) {
                check(viewport == (height + 62f).coerceIn(540f * .39f, 540f * .55f))
            }
        }
        check(homeRowViewportDp(540f, 160f, true) == 238f)
        check(homeRowViewportDp(540f, 400f, false) == 324f)
        val targets=listOf(.70f,.75f,.80f)
        val width=CardSize.entries.map { s ->
            val old=h*.63f*.82f*.8f*s.scale
            val now=h*.63f*bandHeight(s)*ACTIVE_SCALE
            check(abs(now/old - targets[s.ordinal])<.00001f)
            println("$h: $s  ${old*16/9} x $old -> ${now*16/9} x $now")
            now * 16f/9f / ACTIVE_SCALE
        }
        check(width.zipWithNext().all{it.first<it.second})
        for(x in width) for(y in width){
            val widths=listOf(x,y,x,y)
            val gap=h/540f*10
            for(n in 0..100){
                val p=n/100f
                val distance=slotOffset(1,p,widths,gap)-slotOffset(0,p,widths,gap)
                fun projected(w: Float, t: Float): Float {
                    val angle = Math.toRadians(21.0*t)
                    val scale = 1.04 - .175*t
                    return (w*.5*scale*kotlin.math.cos(angle) /
                        (1.0 - scale*.5*kotlin.math.sin(angle)*19/72)).toFloat()
                }
                check(distance > projected(x, p) + projected(y, 1-p))
                if (p == 0f && x == y) check(distance + .36f*y*.865f < h*8/9f)
            }
        }
    }
    for(n in 1..300) for(i in -3*n..3*n){
        val page=carouselIndex(i,n)
        val start=pageStart(page,n)
        check(page in start until start+minOf(5,n))
        check(start>=0 && start+minOf(5,n)<=n && page==Math.floorMod(i,n))
    }
    check(CinemaSize.entries.map{it.factor}==listOf(.85f,1f,1.2f,1.35f,1.5f))
    for(m in ArtStyle.entries.drop(1)){
        check(m.landscape("movie",false)==(m==ArtStyle.BANNERS || m==ArtStyle.MIXED))
        for(t in listOf("series","tv","show","TVShow")) check(m.landscape(t,true)==(m==ArtStyle.BANNERS || m==ArtStyle.REVERSE))
        for(a in 0..5) for(b in 0..5){
            val s=HomeArt(m,a,b)
            check(s.size(true)==CinemaSize.entries.getOrNull(a-1))
            check(s.size(false)==CinemaSize.entries.getOrNull(b-1))
        }
    }
    val all = CinemaRow(ALL_HOME, "All", ALL_HOME)
    val resume = CinemaRow(RESUME, "Resume", RESUME)
    var tested = 0
    for (mode in ArtStyle.entries) {
        val film = CinemaRow(FILMS, "Movies", FILMS, wide = mode.landscape("movie", true))
        val show = CinemaRow(SHOWS, "Series", SHOWS, wide = mode.landscape("series", false))
        val one = film.copy(key = "home_movie")
        val two = show.copy(key = "home_show")
        val choices = listOf(all, film, show, one, two, resume)
        for (b in 0..5) for (p in 0..5) for (size in CinemaSize.entries) {
            val old = HomeSizes(HomeArt(mode,b,p),mapOf(
                one.key to CinemaSize.Extra, two.key to CinemaSize.Compact, RESUME to CinemaSize.Large))
            val preset = old.all(size)
            check(preset == old.edit(all, size, choices))
            check(preset.rows[one.key] == CinemaSize.Extra && preset.rows[two.key] == CinemaSize.Compact)
            check(preset.art.mode == mode && preset.common(choices) == size)
            check(preset.art.size(true) == size && preset.art.size(false) == size)
            check(choices.drop(1).all { preset.effective(it) == size })
            check(preset.all(null).effective(one) == CinemaSize.Extra)
            check(preset.all(null).effective(two) == CinemaSize.Compact)
            for (row in choices.drop(1)) {
                val change = if (size == CinemaSize.Cinematic) CinemaSize.Large else CinemaSize.Cinematic
                val edited = preset.edit(row, change, choices)
                check(edited.effective(row) == change && edited.common(choices) == null)
                if (row != resume) check(edited.effective(resume) == size)
                if (row.wide == true) check(edited.art.poster == preset.art.poster)
                if (row.wide == false) check(edited.art.banner == preset.art.banner)
            }
            tested++
        }
    }
    println("PASS $tested Home presets with custom rows, independent sizes and per-row edits")
    for(i in 0..100) for(s in NavStyle.entries){
        val bar=BarLook(s,i)
        val dark=bar.alpha(0f)
        val bright=bar.alpha(1f)
        check(dark in 0f..1f && bright in dark..1f)
        when(s){
            NavStyle.TRANSPARENT -> check(bright==0f)
            NavStyle.SOLID -> check(dark==1f)
            NavStyle.GLASS -> check(dark==i/100f)
            NavStyle.ADAPTIVE -> if(i>0) check(bright>dark)
        }
    }
    val keys=listOf("art_style","art_banner","art_poster","collection_banner","nav_style","nav_opacity")
    for(k in keys){
        val max=StyleRules.limits.getValue(k)
        val part=StyleRules.part(k)!!
        for(i in -1..max+1) {
            check(StyleRules.valid(k,"$i")==(i in 0..max))
            if(i in 0..max){
                val v=mapOf(part to mapOf(k to "$i"))
                check(decodeStyle(encodeStyle(v))==v)
            }
        }
    }
    println("PASS banner dimensions and gaps, pagination, Home styles and scales, opacity, profile codec")
}
