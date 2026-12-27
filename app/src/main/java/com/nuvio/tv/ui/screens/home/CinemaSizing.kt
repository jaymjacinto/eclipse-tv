package com.nuvio.tv.ui.screens.home

internal enum class CinemaSize(val label: String, val factor: Float) {
    Compact("Compact", .85f), Standard("Standard",1f), Large("Large",1.20f),
    Cinematic("Cinematic",1.35f), Extra("Extra large",1.50f)
}

// The row needs its full zoomed artwork plus the focus inset, title and glow.
// Keep room for the hero. A 150% poster needs about 319dp on a 540dp TV.
internal fun homeRowViewportDp(screen: Float, card: Float, resume: Boolean): Float {
    val required = card + if (resume) 78f else 62f
    return required.coerceIn(screen * .39f, screen * .60f)
}

internal const val FILMS = "@films"
internal const val SHOWS = "@shows"
internal const val RESUME = "@resume"
internal val cinemaDefaults = mapOf(FILMS to CinemaSize.Cinematic, SHOWS to CinemaSize.Large, RESUME to CinemaSize.Large)

internal fun Map<String,CinemaSize>.sizeFor(key: String, group: String): CinemaSize =
    get(key) ?: get(group) ?: cinemaDefaults.getValue(group)

// Zero means keep the saved per-row settings. Explicit formats never rewrite
// the old row choices, and the two size selectors are independent.
internal enum class ArtStyle(val label:String) {
    ROWS("Row settings"), BANNERS("Banners"), POSTERS("Posters"),
    MIXED("Mixed"), REVERSE("Reverse Mixed");

    fun landscape(type:String?, previous:Boolean): Boolean {
        val film=eclipseWideRow(true,type)
        return when(this) {
            ROWS -> previous
            BANNERS -> true
            POSTERS -> false
            MIXED -> film
            REVERSE -> !film
        }
    }
}
internal data class HomeArt(val mode:ArtStyle,val banner:Int,val poster:Int) {
    fun size(wide:Boolean) = CinemaSize.entries.getOrNull((if(wide) banner else poster)-1)
    val changed get() = mode!=ArtStyle.ROWS || banner!=0 || poster!=0
}

// Older profiles may only have per-row preferences. Keep those overrides visible.
internal fun homeArt(values: Map<String, *>): HomeArt {
    val hasShapes = values.keys.any { it.startsWith("shape_") }
    val hasSizes = values.keys.any { it.startsWith("home_") || it == FILMS || it == SHOWS }
    val style = if (hasShapes) ArtStyle.ROWS else ArtStyle.BANNERS
    val size = if (hasSizes) 0 else CinemaSize.Standard.ordinal + 1
    fun read(key: String, default: Int) = values[key]?.toString()?.toIntOrNull() ?: default
    return HomeArt(ArtStyle.entries.getOrElse(read("art_style", style.ordinal)) { style },
        read("art_banner", size), read("art_poster", size))
}

internal const val ALL_HOME = "@all" // Editor target only. Never persisted.

internal data class CinemaRow(
    val key: String, val title: String, val group: String,
    val images: List<String> = emptyList(),
    // Non-catalog rows like Continue Watching have their own layout.
    val wide: Boolean? = null
)

// The renderer, Quick settings and Cinematic Home must resolve the same layers.
// The orientation selectors are optional overrides of the saved row preferences.
internal fun HomeArt.resolveSize(
    key: String, group: String, wide: Boolean?, rows: Map<String, CinemaSize>,
    fallback: CinemaSize = cinemaDefaults.getValue(group)
): CinemaSize = wide?.let { size(it) } ?: rows[key] ?: rows[group] ?: fallback

internal data class HomeSizes(val art: HomeArt, val rows: Map<String, CinemaSize>) {
    fun effective(row: CinemaRow) = art.resolveSize(row.key, row.group, row.wide, rows)

    fun common(choices: List<CinemaRow>): CinemaSize? {
        val resume = rows.sizeFor(RESUME, RESUME)
        if (listOfNotNull(art.size(true), art.size(false)).any { it != resume }) return null
        return resume.takeIf { choices.all { it.key == ALL_HOME || effective(it) == resume } }
    }

    fun all(size: CinemaSize?): HomeSizes {
        val code = size?.let { it.ordinal + 1 } ?: 0
        return copy(
            art = art.copy(banner = code, poster = code),
            // Keep individual row choices. They return when Row settings is selected.
            rows = if (size == null) rows else rows + cinemaDefaults.mapValues { size }
        )
    }

    fun edit(row: CinemaRow, value: CinemaSize?, choices: List<CinemaRow>): HomeSizes {
        if (row.key == ALL_HOME) return all(value)
        // A specific edit must not be silently hidden by an orientation override.
        // Only return the affected format(s) to row control.
        val affected = if (row.key == row.group && row.group != RESUME)
            choices.filter { it.group == row.group } else listOf(row)
        return copy(
            art = art.copy(
                banner = if (affected.any { it.wide == true }) 0 else art.banner,
                poster = if (affected.any { it.wide == false }) 0 else art.poster
            ),
            rows = if (value == null) rows - row.key else rows + (row.key to value)
        )
    }
}
