package com.nuvio.tv.live

import com.nuvio.tv.fitBar
import org.junit.Assert.*
import org.junit.Test

class VisibilityTest {
    private fun stream(name: String, group: String) = Stream(name, group, "", name, null, "https://example.org/$name")
    private val rows = channels(listOf(stream("ACC", "Sports"), stream("Altitude", "Sports"), stream("Altitude 2", "Sports"),
        stream("KIRO", "Local"), stream("KOMO", "Local"), stream("Oxygen", "Cable")), emptyList(), emptyMap(), true)
    private fun key(name: String) = rows.first { it.main.name == name }.key
    private fun Choices.manage() = categoryRows(rows, this, emptyList(), 0)
    private fun Choices.guide() = groups(rows, this, emptyList(), 0)
    private fun Choices.channels(id: String) =
        channelsToManage(rows, this, emptyList(), 0, emptyMap(), id, guide().firstOrNull { it.key == id })!!.rows.map { it.main.name }
    private fun List<CategoryRow>.hidden() = filterNot { it.shown }.map { it.id }.toSet()

    @Test fun hiddenChannelsReturnInTheirUsualPlace() {
        val cfg = Choices(hidden = setOf(key("Altitude")), custom = mapOf("Mine" to listOf(key("Oxygen"), key("Altitude"), key("KIRO"))),
            favorites = listOf(key("Altitude"), key("ACC")))
        assertEquals(listOf("ACC", "Altitude 2"), cfg.guide().first { it.key == "list:Sports" }.rows.map { it.main.name })
        assertEquals(listOf("ACC", "Altitude", "Altitude 2"), cfg.channels("list:Sports"))
        assertEquals(listOf("Oxygen", "Altitude", "KIRO"), cfg.channels("custom:Mine"))
        assertEquals(listOf("Altitude", "ACC"), cfg.channels("favorites"))
        assertEquals(rows.map { it.main.name }, cfg.channels("all"))
        // Channels without listings stay out while that filter is on, but never the hidden ones.
        assertEquals(listOf("Altitude"), cfg.copy(hideNoListings = true).channels("list:Sports"))
    }

    @Test fun everyCategoryCanBeHiddenAndShownAgain() {
        val start = Choices(custom = mapOf("Mine" to listOf(key("KIRO"))))
        val ids = start.manage().map { it.id }
        assertEquals(listOf("favorites", "recent", MOST_WATCHED, "all", "sports", "custom:Mine", "list:Sports", "list:Local", "list:Cable"), ids)
        for (id in ids) {
            val off = start.withCategories(start.manage(), setOf(id))
            assertTrue("$id saves", off.valid())
            assertTrue(off.groupHidden(id))
            assertEquals("$id stays in the list, in place", ids, off.manage().map { it.id })
            assertEquals(setOf(id), off.manage().hidden())
            if (':' in id) assertTrue(off.guide().none { it.key == id })
            assertEquals(start, off.withCategories(off.manage(), emptySet()))
        }
        val none = start.withCategories(start.manage(), ids.toSet())
        assertEquals(ids.toSet(), none.manage().hidden())
        assertEquals(start, none.withCategories(none.manage(), emptySet()))
    }

    // Eclipse 1.3.2 refuses a synced document with unknown fields or other prefixes.
    @Test fun olderVersionsCanReadTheSavedChoices() {
        val cfg = Choices(custom = mapOf("Mine" to emptyList()))
        val off = cfg.withCategories(cfg.manage(), cfg.manage().map { it.id }.toSet())
        assertTrue(off.hiddenGroups.all { it.startsWith("list:") })
        assertEquals(setOf("list:custom:Mine", "list:shortcut:sports"), off.hiddenGroups.filter(::hiddenShortcut).toSet())
    }

    @Test fun untouchedChoicesStayAsTheyWere() {
        val cfg = Choices(hiddenGroups = setOf("list:Local", "list:Gone from the playlist"))
        assertSame(cfg, cfg.withCategories(cfg.manage(), cfg.manage().hidden()))
        assertEquals(setOf("list:Gone from the playlist"), cfg.withCategories(cfg.manage(), emptySet()).hiddenGroups)
    }

    @Test fun groupWithEveryChannelHiddenComesBackWithItsChannels() {
        val local = setOf(key("KIRO"), key("KOMO"))
        val cfg = Choices(hidden = local + key("ACC"))
        assertTrue(cfg.guide().none { it.key == "list:Local" })
        assertEquals(setOf("list:Local"), cfg.manage().hidden())
        assertSame(cfg, cfg.withCategories(cfg.manage(), setOf("list:Local")))
        assertEquals(setOf(key("ACC")), cfg.withCategories(cfg.manage(), emptySet()).hidden)
    }

    @Test fun sharedEntryKeepsTheOtherPlaylistHidden() {
        val a = "list:North${PLAYLIST_BREAK}News"
        val b = "list:South${PLAYLIST_BREAK}News"
        val both = channels(listOf(stream("A", a.removePrefix("list:")), stream("B", b.removePrefix("list:"))), emptyList(), emptyMap(), true)
        val cfg = Choices(hiddenGroups = setOf("list:News"))
        val list = categoryRows(both, cfg, emptyList(), 0)
        assertEquals(setOf(a, b), list.hidden())
        assertEquals(setOf(b), cfg.withCategories(list, setOf(b)).hiddenGroups)
    }

    @Test fun barAlwaysHasRoomForWholeNames() {
        for (room in 300..900 step 10) {
            val fit = fitBar(9, { it * 36f }, { room - if (it) 87f else 0f })
            assertTrue("room $room", 9 * fit.pad + fit.size * 36f <= maxOf(room.toFloat(), 9 * 36f) + .1f)
        }
        assertEquals(14, fitBar(9, { it * 36f }, { 900f }).size)
        assertTrue(fitBar(9, { it * 36f }, { 900f }).wordmark)
    }

    // The lists are built off the main thread when they are opened. This guards against a slow step per channel.
    @Test fun largePlaylistsOpenQuickly() {
        val big = channels((0 until 40_000).map { stream("Channel $it", "Group ${it % 900}") }, emptyList(), emptyMap(), true)
        val cfg = Choices(hidden = big.take(1200).map { it.key }.toSet())
        val start = System.nanoTime()
        val rows = categoryRows(big, cfg, emptyList(), 0)
        val all = channelsToManage(big, cfg, emptyList(), 0, emptyMap(), "all", null)!!
        val ms = (System.nanoTime() - start) / 1_000_000
        println("Visibility lists for 40,000 channels: $ms ms")
        assertEquals(905, rows.size); assertEquals(big.size, all.rows.size)
        assertTrue("$ms ms", ms < 3000)
    }
}
