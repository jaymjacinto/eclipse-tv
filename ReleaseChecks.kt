package com.nuvio.tv.updater

fun main() {
    val hash = "fa".repeat(32)
    fun valid(v: String, channel: UpdateChannel = UpdateChannel.BETA, bytes: Long = 155000000L,
              digest: String = hash, code: Long = 1105) = validRelease(v, code, bytes, digest, channel)
    val rc = "1.1.2-rc.1"
    check(VersionUtils.isRemoteNewer("1.1.2", "1.1.2-rc.3"))
    check(UpdateChannel.defaultForVersion("1.1.2") == UpdateChannel.STABLE)
    check(UpdateChannel.fromStoredValue("beta") == UpdateChannel.BETA)
    check(!VersionUtils.isRemoteNewer("1.1.2", "1.1.2"))
    check(valid(rc))
    check(!valid(rc, UpdateChannel.STABLE))
    check(valid("1.1.2", UpdateChannel.STABLE))
    check(!valid("bogus"))
    check(!valid("1.1.2/other"))
    check(!valid(rc, bytes = 0))
    check(!valid(rc, bytes = 536870913))
    check(!valid(rc, digest = "abc"))
    check(!valid(rc, code = -1))
    check(VersionUtils.isRemoteNewer(rc, "1.1.1-eclipse.rt4"))
    check(VersionUtils.isRemoteNewer("1.1.2-rc.10", "1.1.2-rc.9"))
    check(VersionUtils.isRemoteNewer("1.1.2", rc))
    check(!VersionUtils.isRemoteNewer(rc, rc))
    check(!UpdateBannerPolicy.shouldShow(true, false, true, rc, rc))
    check(UpdateBannerPolicy.shouldShow(true, true, false, rc, rc))
    check(!UpdateBannerPolicy.shouldShow(false, true, true, null, rc))
    println("20 update metadata, ordering and notification checks passed")
}
