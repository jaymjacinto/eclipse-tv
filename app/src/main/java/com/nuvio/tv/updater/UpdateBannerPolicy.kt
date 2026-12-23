package com.nuvio.tv.updater

internal object UpdateBannerPolicy {
    fun shouldShow(
        isRemoteNewer: Boolean,
        force: Boolean,
        bannerEnabled: Boolean,
        dismissedTag: String?,
        updateTag: String,
        important: Boolean
    ): Boolean {
        if (!isRemoteNewer) return false
        if (force) return true
        return important && bannerEnabled && dismissedTag != updateTag
    }
}
