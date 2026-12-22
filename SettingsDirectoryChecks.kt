package com.nuvio.tv.ui.screens.settings

fun main() {
    for (mask in 0..15) {
        val visible = visibleSettingsCategories(mask and 1 != 0, mask and 2 != 0, mask and 4 != 0, mask and 8 != 0)
        val groups = eclipseGroups(visible)
        val flat = groups.flatMap { it.second }
        check(flat.toSet() == visible.toSet() && flat.size == visible.size)
        check(groups.first().second.first() == SettingsCategory.APPEARANCE)
        check(groups.all { it.second.size in 1..4 })
        val accounts = groups.single { it.first == "Accounts" }
        check(opensSettingsGroup(accounts.first,accounts.second.size))
        check(accounts.second.count { it == SettingsCategory.ECLIPSE_SYNC } == 1)
        check(SettingsCategory.STARTUP in flat)
        check(groups.single { it.first == "Live TV" }.second == listOf(SettingsCategory.LIVE_TV))
        check((SettingsCategory.PROFILES in flat) == (mask and 1 != 0))
        check((SettingsCategory.ACCOUNT in flat) == (mask and 1 != 0))
        check((SettingsCategory.WATCH_PARTY in flat) == (mask and 8 != 0))
        check((SettingsCategory.DEBUG in flat) == (mask and 6 == 4))
    }
    println("All 16 directory configurations passed")
}
