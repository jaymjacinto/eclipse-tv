package com.nuvio.tv

internal data class ReleasePage(val title:String, val body:String)

internal val releasePages = listOf(
    ReleasePage("Eclipse 1.3.1 Beta 3 · Changes since 1.3.0",
        "Scrolling improvements, a redesigned player and more control over Live TV. Signed-in profiles now share Live TV sources. Changing or removing one affects everyone on the account."),
    ReleasePage("Add several sources from your phone",
        "Scan once in Live TV → Sources → Add a source. Send M3U links, Xtream accounts or XMLTV guides within five minutes. Keep using the same page. On your TV, select a pending source to edit or remove it. Choose Save all once when done. Nothing is saved until you approve it on TV. Use trusted Wi-Fi only. The local HTTP form is unencrypted."),
    ReleasePage("Collections and Settings",
        "Groups slide up or down with the remote. Each remembers its selected card. Horizontal movement follows changes of direction. Settings prepares nearby options for quick scrolling and reversals."),
    ReleasePage("Live TV sources and privacy",
        "Playlists, Xtream logins, guide links and custom user agents are shared across signed-in profiles. Eclipse combines saved sources and removes exact duplicates. Favorites, history, hidden channels and guide layout stay personal. Guests keep local sources. Sign in only on trusted TVs."),
    ReleasePage("Moving to another TV",
        "On the TV with your sources, check Settings → Live TV → Eclipse Sync. Once the service is connected and your sources are synced, sign in to the same account on the new TV. There is no separate pairing code. Each TV downloads its own channels and schedules. The service stores the source list encrypted and can recover its key for signed-in users."),
    ReleasePage("Guide fixes",
        "When several guides disagree on a station’s schedule, the first guide takes priority. Other guides fill gaps and can add matching artwork. Short shows stay selectable. If a title cannot fit, select the slot to read it above the grid. The first launch rebuilds the guide preview."),
    ReleasePage("Check your guides",
        "Open Settings → Live TV → Sources → XMLTV guides. Expand the list to see matched program counts, the last successful refresh and errors for each feed. Retry just the feed that failed. Eclipse keeps the previous listings when available."),
    ReleasePage("Channels and groups",
        "Hide or reorder multiple provider groups together. Hold OK on a channel to move or copy it. In Categories, choose Hide shortcuts to give channel groups more room. Select Show shortcuts to bring them back. Automatic name cleanup removes common provider labels. You can add your own words, preview the changes or keep custom names."),
    ReleasePage("Live playback",
        "Eclipse buffers more video after an interruption and limits repeated reconnects. This may put a live broadcast a few seconds further behind. When a channel has several sources, hold OK to try a backup feed."),
    ReleasePage("Movies and series",
        "The redesigned playback controls include 10-second jumps, poster art when available and a timeline with buffered video and chapter marks. Press Up to focus the timeline, then Left or Right to seek. The gear opens playback speed, aspect ratio and stream information."),
    ReleasePage("Navigation and appearance",
        "Settings keeps visible rows in place as you move between them. Home cards and trailer fades do less work during animations. Live TV loads the visible time range and skips queued movement on fast jumps. Settings has a sharper eclipse background, charcoal cards and highlights in your profile color. Find Jellyfin and Emby under Settings → Connections → Media servers."),
    ReleasePage("Check scrolling on your TV",
        "Select Frame check from the top gear and scroll for 30 seconds. The percentage shows how many sampled interface frames finished within 16.7 milliseconds. The p95 value is the time that 95 percent of sampled frames met or beat. Hz shows the display refresh rate. This check excludes the video frame rate and sends no data."),
    ReleasePage("Update notices",
        "Only important releases prompt you automatically. You can still check for updates manually. Your automatic installation preference stays the same."),
)
internal val eclipseReleaseNotes by lazy {
    releasePages.joinToString("\n\n") { it.title + "\n" + it.body }
}
