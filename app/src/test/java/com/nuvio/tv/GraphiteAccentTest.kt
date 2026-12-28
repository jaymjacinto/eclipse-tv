package com.nuvio.tv

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class GraphiteAccentTest {
    @Test fun `every accent has a name, a tint and room in the sync rules`() {
        assertEquals("Graphite", accentNames.last())
        assertEquals(accents.size, accentNames.size)
        assertEquals(accents.lastIndex, StyleRules.limits["accent"])
        assertEquals(tintNames.lastIndex, StyleRules.limits["gradient_profiles_tint"])
        assertEquals(tintNames.lastIndex, StyleRules.limits["gradient_collections_tint"])
        assertTrue(StyleRules.valid("accent", "5"))
        assertFalse(StyleRules.valid("accent", "6"))
        val saved = mapOf(SyncPart.COLORS to mapOf("accent" to "5", "gradient_profiles_tint" to "7"))
        assertEquals(saved, decodeStyle(encodeStyle(saved)))
    }

    @Test fun `graphite turns the backgrounds grey and leaves the other accents as they were`() {
        fun amounts(i: Int) = sceneMatrix(accents[i]).let { m -> List(3) { 1f - m[it * 5] } }
        val grey = amounts(5)
        assertTrue("$grey", grey.max() - grey.min() < .1f)
        for (i in 0..4) {
            val c = listOf(accents[i].red, accents[i].green, accents[i].blue)
            amounts(i).forEachIndexed { n, amount ->
                assertEquals(.13f + .87f * (c[n] - c.min()) / (c.max() - c.min()), amount, .0001f)
            }
        }
    }
}
