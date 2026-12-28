package com.nuvio.tv

import android.app.Application
import com.nuvio.tv.core.profile.ProfileManager
import com.nuvio.tv.data.local.ProfileDataStore
import com.nuvio.tv.domain.model.UserProfile
import io.mockk.coEvery
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [34])
class NewProfileStyleTest {
    private val app = RuntimeEnvironment.getApplication()
    private val stored = MutableStateFlow(listOf(UserProfile(1, "One", "#1E88E5")))
    private val manager = ProfileManager(
        mockk<ProfileDataStore>(relaxed = true) {
            every { profilesList } returns stored
            every { activeProfileId } returns flowOf(1)
            every { hasEverSelectedProfile } returns flowOf(true)
            every { rememberLastProfileEnabled } returns flowOf(false)
            every { confirmExitEnabled } returns flowOf(false)
            every { startupSplashEnabled } returns flowOf(true)
            coEvery { upsertProfile(any()) } answers { stored.value += firstArg<UserProfile>() }
            coEvery { deleteProfile(any()) } answers { stored.value = stored.value.filterNot { it.id == firstArg<Int>() } }
        },
        mockk(relaxed = true), emptySet(), app
    )

    private fun prefs(name: String) = app.getSharedPreferences(name, 0)
    private fun style(id: Int) = EclipseStyle(app, "viewer", id)
    private fun EclipseStyle.accent() = prefs.getInt("accent", 0)

    @Test fun `a new profile starts in graphite and keeps what it picks next`() = runTest {
        prefs("eclipse_profiles").edit().putInt("accent_1", 2).commit()
        manager.profiles.first { it.isNotEmpty() }
        val id = manager.createProfile("Two", "#1E88E5")!!.id
        assertEquals(GRAPHITE, style(id).accent())
        style(id).prefs.edit().putInt("accent", 3).commit()
        assertEquals(3, style(id).accent())
        assertEquals("The other profile keeps its color", 2, style(1).accent())
    }

    @Test fun `a fresh install starts in graphite`() = assertEquals(GRAPHITE, style(1).accent())

    @Test fun `profiles from before keep their colors`() {
        // Opened in an earlier version without ever picking an accent.
        style(2).prefs.edit().clear().putBoolean("_migrated", true).commit()
        assertEquals(0, style(2).accent())
        prefs("eclipse_profiles").edit().putInt("spotlight_accent_3", 4).commit()
        assertEquals(4, style(3).accent())
        assertEquals("No pick of its own on an older install", 0, style(4).accent())
    }

    @Test fun `a new profile does not inherit from a deleted one`() = runTest {
        manager.profiles.first { it.isNotEmpty() }
        val id = manager.createProfile("Two", "#1E88E5")!!.id
        style(id).prefs.edit().putInt("accent", 3).putInt("gradient_profiles", 7).putString("@films", "Large")
            .putBoolean("_auto", false).commit()
        manager.deleteProfile(id)
        manager.profiles.first { it.size == 1 }
        assertEquals(id, manager.createProfile("Three", "#1E88E5")!!.id)
        val fresh = style(id)
        assertEquals(mapOf("accent" to "$GRAPHITE"), fresh.snapshot())
        assertFalse("Turning sync off on this TV is not a color", fresh.enabled())
    }

    @Test fun `a deleted profile that was never opened leaves no marker`() = runTest {
        manager.profiles.first { it.isNotEmpty() }
        val id = manager.createProfile("Two", "#1E88E5")!!.id
        manager.deleteProfile(id)
        assertFalse(NewProfiles.take(app, id))
    }

    @Test fun `a deleted profile's cloud colors do not come back`() {
        val old = mapOf(SyncPart.COLORS to mapOf("accent" to "3"))
        val local = mapOf("accent" to "$GRAPHITE")
        fun merged(cloud: Map<SyncPart, StyleValues>) = StyleRules.plan(
            listOf(SyncPart.COLORS), StyleRules.leftOver(old, cloud), local, cloud, emptyMap(), SyncAction.MERGE
        ).accepted[SyncPart.COLORS]
        assertEquals("Leftover", local, merged(old))
        assertEquals("Cloud copy already gone", local, merged(emptyMap()))
        val other = mapOf(SyncPart.COLORS to mapOf("accent" to "1"))
        assertEquals("Set on another TV first", other[SyncPart.COLORS], merged(other))
    }
}
