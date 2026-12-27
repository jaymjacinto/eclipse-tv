package com.nuvio.tv

import android.content.Context
import android.content.SharedPreferences
import io.mockk.every
import io.mockk.mockk
import org.junit.Assert.*
import org.junit.Test

class EclipseSyncDefaultsTest {
    private fun style(account: String? = "viewer", saved: Map<String, Boolean> = emptyMap()): EclipseStyle {
        val context = mockk<Context>()
        val prefs = mockk<SharedPreferences>()
        every { context.getSharedPreferences(any(), 0) } returns prefs
        every { prefs.contains("_migrated") } returns true
        every { prefs.getBoolean(any(), any()) } answers {
            saved[firstArg<String>()] ?: secondArg<Boolean>()
        }
        return EclipseStyle(context, account, 1)
    }

    @Test fun navigationDefaultsToTransparentAndKeepsStoredStyles() {
        assertEquals(NavStyle.TRANSPARENT, NavStyle.default)
        assertEquals(0f, BarLook(NavStyle.default, 86).alpha(1f), 0f)
        assertEquals(NavStyle.TRANSPARENT, NavStyle.fromPreference(-1))
        assertEquals(NavStyle.GLASS, NavStyle.fromPreference(1))
        assertEquals(NavStyle.SOLID, NavStyle.fromPreference(2))
        assertEquals(NavStyle.ADAPTIVE, NavStyle.fromPreference(3))
    }

    @Test fun allFourCategoriesStartEnabledForSignedInProfiles() {
        val profile = style()
        assertTrue(profile.enabled())
        assertEquals(listOf(SyncPart.COLORS, SyncPart.HOME, SyncPart.COLLECTIONS, SyncPart.MOTION), profile.parts())
    }

    @Test fun guestsNeverActivateSync() {
        assertFalse(style(null).enabled())
        assertFalse(style(null, mapOf("_auto" to true)).enabled())
    }

    @Test fun respectsExplicitSwitchesAndSkippedCategories() {
        assertFalse(style(saved = mapOf("_auto" to false)).enabled())
        val profile = style(saved = mapOf("_auto" to true, "_sync_HOME" to false))
        assertTrue(profile.enabled())
        assertEquals(listOf(SyncPart.COLORS, SyncPart.COLLECTIONS, SyncPart.MOTION), profile.parts())
    }

    @Test fun sportsSyncDoesNotInterruptStyleChanges() {
        val profile = style()
        for (key in listOf("hub_config", "hub_retry", "hub_base_v2", "hub_follows", "live_options_base")) {
            profile.listener.onSharedPreferenceChanged(profile.prefs, key)
        }
        assertEquals(0, profile.changed)
        profile.listener.onSharedPreferenceChanged(profile.prefs, "nav_style")
        assertEquals(1, profile.changed)
        profile.applyingCloud = true
        profile.listener.onSharedPreferenceChanged(profile.prefs, "collection_scale")
        assertEquals(1, profile.changed)
    }

    @Test fun firstMergeUsesCloudAndFillsMissingCategories() {
        val profile = style()
        val local = mapOf("nav_style" to "1", "layout" to "POSTER", "accent" to "1", "@films" to "Compact")
        val existing = mapOf(SyncPart.COLORS to mapOf("accent" to "2"))
        val merged = StyleRules.plan(profile.parts(), emptyMap(), local, existing, emptyMap(), SyncAction.MERGE)
        assertEquals(existing.getValue(SyncPart.COLORS), merged.accepted[SyncPart.COLORS])
        assertEquals(mapOf("layout" to "POSTER"), merged.cloud[SyncPart.COLLECTIONS])
        assertEquals(mapOf("nav_style" to "1"), merged.cloud[SyncPart.MOTION])
        assertEquals(mapOf("@films" to "Compact"), merged.cloud[SyncPart.HOME])
        assertEquals(merged.cloud, merged.accepted)
        assertEquals(merged.cloud, merged.baseline)
    }
}
