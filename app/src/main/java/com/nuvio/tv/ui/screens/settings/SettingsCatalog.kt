package com.nuvio.tv.ui.screens.settings

internal enum class SettingsRailGroup {
    YOU,
    LOOK,
    WATCH,
    SERVICES,
    SYSTEM
}

internal enum class SettingsCategory(val group: SettingsRailGroup) {
    ACCOUNT(SettingsRailGroup.YOU),
    PROFILES(SettingsRailGroup.YOU),
    ECLIPSE_SYNC(SettingsRailGroup.YOU),
    WATCH_PARTY(SettingsRailGroup.YOU),
    APPEARANCE(SettingsRailGroup.LOOK),
    LAYOUT(SettingsRailGroup.LOOK),
    CONTENT_DISCOVERY(SettingsRailGroup.WATCH),
    PLAYBACK(SettingsRailGroup.WATCH),
    INTEGRATION(SettingsRailGroup.SERVICES),
    MEDIA_SERVERS(SettingsRailGroup.SERVICES),
    TRACKING(SettingsRailGroup.SERVICES),
    LIVE_TV(SettingsRailGroup.SERVICES),
    ADVANCED(SettingsRailGroup.SYSTEM),
    STARTUP(SettingsRailGroup.SYSTEM),
    ABOUT(SettingsRailGroup.SYSTEM),
    DEBUG(SettingsRailGroup.SYSTEM),
    EXPERIENCE(SettingsRailGroup.SYSTEM)
}

internal fun visibleSettingsCategories(
    isPrimaryProfile: Boolean,
    isEssentialMode: Boolean,
    isDebugBuild: Boolean,
    isWatchPartyAvailable: Boolean = false
): List<SettingsCategory> = SettingsCategory.entries.filter { category ->
    when (category) {
        SettingsCategory.ACCOUNT,
        SettingsCategory.PROFILES -> isPrimaryProfile
        SettingsCategory.WATCH_PARTY -> isWatchPartyAvailable
        SettingsCategory.DEBUG -> isDebugBuild && !isEssentialMode
        SettingsCategory.EXPERIENCE -> false
        else -> true
    }
}

internal fun List<SettingsCategory>.startsNewGroup(index: Int): Boolean =
    index > 0 && this[index - 1].group != this[index].group

// Filter the dashboard using the same rules as the underlying destinations.
internal fun eclipseGroups(visible: Collection<SettingsCategory>) = listOf(
    "Appearance" to listOf(SettingsCategory.APPEARANCE),
    "Home & Collections" to listOf(SettingsCategory.LAYOUT, SettingsCategory.CONTENT_DISCOVERY),
    "Playback" to listOf(SettingsCategory.PLAYBACK),
    "Live TV" to listOf(SettingsCategory.LIVE_TV),
    "Accounts" to listOf(SettingsCategory.ACCOUNT, SettingsCategory.PROFILES, SettingsCategory.ECLIPSE_SYNC, SettingsCategory.WATCH_PARTY),
    "Connections" to listOf(SettingsCategory.MEDIA_SERVERS, SettingsCategory.INTEGRATION, SettingsCategory.TRACKING),
    "System" to listOf(SettingsCategory.STARTUP, SettingsCategory.ADVANCED, SettingsCategory.ABOUT, SettingsCategory.DEBUG, SettingsCategory.EXPERIENCE)
).map { (title, items) -> title to items.filter { it in visible } }.filter { it.second.isNotEmpty() }

// Keep the Accounts page even when Sync is the only permitted destination.
internal fun opensSettingsGroup(title: String, count: Int) =
    count != 1 || title == "Appearance" || title == "Accounts"

// Pair appearance with layout and playback with Live TV. Keep account and
// system tools on the last line, including when a profile hides sections.
internal fun settingsRows(count: Int): List<IntRange> = when (count) {
    7 -> listOf(0..1, 2..3, 4..6)
    5 -> listOf(0..1, 2..4)
    6 -> listOf(0..2, 3..5)
    else -> (0 until count).step(2).map { it..minOf(it + 1, count - 1) }
}
