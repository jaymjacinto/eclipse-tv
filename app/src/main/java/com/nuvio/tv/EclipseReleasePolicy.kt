package com.nuvio.tv

internal fun shouldShowRelease(firstInstall: Long, lastUpdate: Long, seen: Int, current: Int) =
    firstInstall > 0 && lastUpdate > firstInstall && seen < current && current == 1118
