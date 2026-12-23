package com.nuvio.tv.live

import androidx.compose.ui.graphics.Color
import com.nuvio.tv.livetv.model.ChannelGroup
import com.nuvio.tv.livetv.ui.guideRail
import com.nuvio.tv.ui.theme.*
import org.junit.Assert.*
import org.junit.Test

class GuideRailTest {
    private val fixed = listOf(ChannelGroup.SEARCH, ChannelGroup.FAVORITES, ChannelGroup.RECENT,
        ChannelGroup.ALL, "sports").map { ChannelGroup(it, it, 0, true) }
    private val folders = listOf("list:x", "custom:Seattle", "list:y").map { ChannelGroup(it,it,42) }

    @Test fun togglingLeavesProviderOrderAndFocusTargetsIntact() {
        val expanded = guideRail(fixed+folders, false)
        val collapsed = guideRail(fixed+folders, true)
        assertTrue(collapsed.collapsed)
        assertTrue(collapsed.shortcuts.isEmpty())
        assertEquals(fixed,expanded.shortcuts)
        assertEquals(folders,collapsed.providers)
        assertEquals(folders,expanded.providers)
        for (g in fixed) {
            assertFalse(expanded.focusToggle(g.id))
            assertTrue(collapsed.focusToggle(g.id))
        }
        for (g in folders) assertFalse(collapsed.focusToggle(g.id))
        assertTrue(collapsed.focusToggle("removed"))
    }

    @Test fun noDeadEndOnEmptyFeedOrAfterHidingAllGroups() {
        assertEquals(fixed,guideRail(fixed,true).shortcuts)
        assertFalse(guideRail(fixed,true).canCollapse)
        assertFalse(guideRail(emptyList(),true).canCollapse)
        assertEquals(folders,guideRail(folders,true).providers)
        assertFalse(guideRail(folders,true).canCollapse)
    }

    @Test fun surfaceColorsStayCharcoalAcrossProfiles() {
        val accents=listOf(Color(0xFF89D8FE),Color(0xFFFFAEBB),Color(0xFFFFC268))
        val sets=accents.map { accent ->
            val palette=ThemeColors.Ocean.withEclipseAccent(accent)
            assertEquals(accent,palette.focusRing)
            assertEquals(accent,palette.secondary)
            assertEquals(Color(0xFF26262A),palette.backgroundCard)
            assertNotEquals(palette.focusBackground,palette.backgroundCard)
            listOf(palette.background,palette.backgroundElevated,palette.backgroundCard,palette.panel,
                palette.surface,palette.surfaceVariant,palette.field,palette.modal,palette.menu).onEach {
                assertTrue(maxOf(it.red,it.green,it.blue)-minOf(it.red,it.green,it.blue)<.025f)
            }
        }
        assertEquals(1,sets.distinct().size)
    }
}
