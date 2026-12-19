package com.nuvio.tv.updater

internal fun validRelease(version: String, code: Long, size: Long, hash: String, channel: UpdateChannel) =
    version.matches(Regex("""[0-9]+\.[0-9]+\.[0-9]+(-[a-zA-Z0-9.-]+)?""")) &&
    VersionUtils.parse(version) != null &&
    (channel == UpdateChannel.BETA || !VersionUtils.isPrerelease(version)) &&
    code in 1L..2100000000L && size in 1L..536870912L && hash.matches(Regex("[0-9a-f]{64}"))
