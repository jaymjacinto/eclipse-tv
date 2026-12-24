package com.nuvio.tv.updater

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class UpdateBannerPolicyTest {

    @Test fun routineReleasesStayQuietUnlessRequested() {
        assertFalse(UpdateBannerPolicy.shouldShow(true, false, true, null, "1.3.2", important = false))
        assertTrue(UpdateBannerPolicy.shouldShow(true, true, false, "1.3.2", "1.3.2", important = false))
        assertFalse(UpdateBannerPolicy.shouldShow(false, true, true, null, "1.3.2", important = false))
    }

    @Test fun highlightsApplyOnlyToTheIntendedBuild() {
        val message = requireNotNull(com.nuvio.tv.releaseHighlight(1158))
        assertTrue(message.length <= 300 && message.startsWith("Since 1.3.0") && message.contains("share Live TV sources") && message.contains("scrolling") && message.contains("listings"))
        assertTrue(com.nuvio.tv.releaseHighlight(1159)?.contains("Save all") == true)
        assertTrue(com.nuvio.tv.releaseHighlight(1161) == null)
    }

    @Test
    fun `automatic check shows a new update when the banner is enabled`() {
        assertTrue(
            UpdateBannerPolicy.shouldShow(
                isRemoteNewer = true,
                force = false,
                bannerEnabled = true,
                dismissedTag = null,
                important = true,
                updateTag = "v1.2.0"
            )
        )
    }

    @Test
    fun `dismissed update stays hidden during automatic checks`() {
        assertFalse(
            UpdateBannerPolicy.shouldShow(
                isRemoteNewer = true,
                force = false,
                bannerEnabled = true,
                dismissedTag = "v1.2.0",
                important = true,
                updateTag = "v1.2.0"
            )
        )
    }

    @Test
    fun `a newer tag is shown after the previous update was dismissed`() {
        assertTrue(
            UpdateBannerPolicy.shouldShow(
                isRemoteNewer = true,
                force = false,
                bannerEnabled = true,
                dismissedTag = "v1.2.0",
                important = true,
                updateTag = "v1.3.0"
            )
        )
    }

    @Test
    fun `manual check shows the update despite dismissal and disabled banner`() {
        assertTrue(
            UpdateBannerPolicy.shouldShow(
                isRemoteNewer = true,
                force = true,
                bannerEnabled = false,
                dismissedTag = "v1.2.0",
                important = true,
                updateTag = "v1.2.0"
            )
        )
    }

    @Test
    fun `current version never shows as an update`() {
        assertFalse(
            UpdateBannerPolicy.shouldShow(
                isRemoteNewer = false,
                force = true,
                bannerEnabled = true,
                dismissedTag = null,
                important = true,
                updateTag = "v1.2.0"
            )
        )
    }
}
