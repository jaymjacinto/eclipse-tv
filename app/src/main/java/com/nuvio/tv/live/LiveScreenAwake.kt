package com.nuvio.tv.live

internal fun shouldKeepLiveScreenAwake(
    visible: Boolean,
    playing: Boolean,
    buffering: Boolean,
    wantsPlay: Boolean,
    suppressed: Boolean,
    failed: Boolean
): Boolean = visible && wantsPlay && !suppressed && !failed && (playing || buffering)
