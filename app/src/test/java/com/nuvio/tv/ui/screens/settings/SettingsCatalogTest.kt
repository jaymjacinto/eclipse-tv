package com.nuvio.tv.ui.screens.settings

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SettingsCatalogTest {

    @Test
    fun dashboardIncludesEveryVisibleDestinationOnce() {
        allCombinations().forEach { categories ->
            val pages = eclipseGroups(categories)
            val rows = settingsRows(pages.size)
            assertEquals(pages.indices.toList(), rows.flatMap { it.toList() })
            assertTrue(rows.size <= 3)
            pages.forEach { (_, items) ->
                assertEquals(items.indices.toList(), settingsRows(items.size).flatMap { it.toList() })
            }
        }
    }

    @Test fun mediaServersAreDirectlyUnderConnectionsForAllProfiles() {
        allCombinations().forEach { categories ->
            val owners = eclipseGroups(categories).filter { SettingsCategory.MEDIA_SERVERS in it.second }
            assertEquals("Connections", owners.single().first)
            assertEquals(SettingsCategory.MEDIA_SERVERS, owners.single().second.first())
        }
    }

    @Test
    fun `primary profile in advanced debug build sees every category in group order`() {
        val categories = visibleSettingsCategories(
            isPrimaryProfile = true,
            isEssentialMode = false,
            isDebugBuild = true
        )

        assertEquals(
            listOf(
                SettingsCategory.ACCOUNT,
                SettingsCategory.PROFILES,
                SettingsCategory.ECLIPSE_SYNC,
                SettingsCategory.APPEARANCE,
                SettingsCategory.LAYOUT,
                SettingsCategory.CONTENT_DISCOVERY,
                SettingsCategory.PLAYBACK,
                SettingsCategory.INTEGRATION,
                SettingsCategory.MEDIA_SERVERS,
                SettingsCategory.TRACKING,
                SettingsCategory.LIVE_TV,
                SettingsCategory.ADVANCED,
                SettingsCategory.STARTUP,
                SettingsCategory.ABOUT,
                SettingsCategory.DEBUG
            ),
            categories
        )
    }

    @Test
    fun `secondary profile does not see account or profiles`() {
        val categories = visibleSettingsCategories(
            isPrimaryProfile = false,
            isEssentialMode = false,
            isDebugBuild = false
        )

        assertFalse(SettingsCategory.ACCOUNT in categories)
        assertFalse(SettingsCategory.PROFILES in categories)
        assertEquals(SettingsCategory.ECLIPSE_SYNC, categories.first())
    }

    @Test
    fun `debug is hidden in release builds and in essential mode`() {
        assertFalse(SettingsCategory.DEBUG in visibleSettingsCategories(true, isEssentialMode = false, isDebugBuild = false))
        assertFalse(SettingsCategory.DEBUG in visibleSettingsCategories(true, isEssentialMode = true, isDebugBuild = true))
    }

    @Test
    fun `experience never appears in the rail`() {
        allCombinations().forEach { categories ->
            assertFalse(SettingsCategory.EXPERIENCE in categories)
        }
    }

    @Test
    fun `about is the last regular category`() {
        allCombinations().forEach { categories ->
            val withoutDebug = categories - SettingsCategory.DEBUG
            assertEquals(SettingsCategory.ABOUT, withoutDebug.last())
        }
    }

    @Test
    fun `each group is contiguous in every configuration`() {
        allCombinations().forEach { categories ->
            val groupRuns = categories.map { it.group }.fold(mutableListOf<SettingsRailGroup>()) { runs, group ->
                if (runs.lastOrNull() != group) runs.add(group)
                runs
            }
            assertEquals(groupRuns.distinct(), groupRuns)
        }
    }

    @Test
    fun `dividers are placed only where the group changes`() {
        val categories = visibleSettingsCategories(
            isPrimaryProfile = true,
            isEssentialMode = false,
            isDebugBuild = true
        )
        val dividerBefore = categories.indices.filter { categories.startsNewGroup(it) }.map { categories[it] }

        assertEquals(
            listOf(
                SettingsCategory.APPEARANCE,
                SettingsCategory.CONTENT_DISCOVERY,
                SettingsCategory.INTEGRATION,
                SettingsCategory.ADVANCED
            ),
            dividerBefore
        )
        assertFalse(categories.startsNewGroup(0))
    }

    @Test
    fun `secondary profile rail starts without a divider`() {
        val categories = visibleSettingsCategories(
            isPrimaryProfile = false,
            isEssentialMode = true,
            isDebugBuild = false
        )
        assertFalse(categories.startsNewGroup(0))
        assertTrue(categories.startsNewGroup(categories.indexOf(SettingsCategory.CONTENT_DISCOVERY)))
    }

    @Test
    fun `watch party shows for every profile only while available`() {
        listOf(true, false).forEach { primary ->
            val available = visibleSettingsCategories(primary, isEssentialMode = false, isDebugBuild = false, isWatchPartyAvailable = true)
            val unavailable = visibleSettingsCategories(primary, isEssentialMode = false, isDebugBuild = false, isWatchPartyAvailable = false)
            assertTrue(SettingsCategory.WATCH_PARTY in available)
            assertFalse(SettingsCategory.WATCH_PARTY in unavailable)
        }
        assertEquals(
            listOf(SettingsCategory.ACCOUNT, SettingsCategory.PROFILES, SettingsCategory.ECLIPSE_SYNC, SettingsCategory.WATCH_PARTY),
            visibleSettingsCategories(true, isEssentialMode = false, isDebugBuild = false, isWatchPartyAvailable = true).take(4)
        )
    }

    @Test
    fun `Accounts always opens a page with one Sync tile and preserves management permissions`() {
        allCombinations().forEach { categories ->
            val pages = eclipseGroups(categories)
            val page = pages.single { it.first == "Accounts" }
            assertTrue(opensSettingsGroup(page.first, page.second.size))
            assertEquals(1, pages.flatMap { it.second }.count { it == SettingsCategory.ECLIPSE_SYNC })
            assertTrue(SettingsCategory.ECLIPSE_SYNC in page.second)
            assertEquals(categories.filter { it.group == SettingsRailGroup.YOU }, page.second)
        }
        assertEquals(listOf(SettingsCategory.ECLIPSE_SYNC),
            eclipseGroups(visibleSettingsCategories(false, false, false)).single { it.first == "Accounts" }.second)
    }

    private fun allCombinations(): List<List<SettingsCategory>> =
        listOf(true, false).flatMap { primary ->
            listOf(true, false).flatMap { essential ->
                listOf(true, false).flatMap { debug ->
                    listOf(true, false).map { watchParty ->
                        visibleSettingsCategories(primary, essential, debug, watchParty)
                    }
                }
            }
        }
}
