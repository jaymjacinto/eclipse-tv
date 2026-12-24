package com.nuvio.tv

internal fun shouldShowRelease(firstInstall: Long, lastUpdate: Long, seen: Int, current: Int) =
    firstInstall > 0 && lastUpdate > firstInstall && seen < current && current >= 1130

// Opt in per build. A routine build must never repeat the last announcement.
internal fun releaseHighlight(code: Int): String? = when (code) {
    1158 -> "Since 1.3.0\n\nSmoother scrolling, redesigned playback controls and a fix for overlapping TV listings.\n\nOrganize channels in bulk and collapse guide shortcuts to see more groups.\n\nAll profiles on your account now share Live TV sources. Editing or removing a source affects everyone."
    1159 -> "Smoother Collections and Settings navigation. Scan once to send multiple Live TV sources, then choose Save all on your TV.\n\nSince 1.3.0, signed-in profiles share Live TV sources. Edits affect everyone on the account."
    1160 -> "Discover now shows details as you browse. Library adds quick filters and playback progress. Collections skips duplicate logos on custom covers."
    else -> null
}
