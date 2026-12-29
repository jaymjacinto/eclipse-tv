package com.nuvio.tv

internal data class ReleasePage(val title:String, val body:String)

internal val releasePages = listOf(
    ReleasePage("Eclipse TV 1.3.2",
        "Install it over your current Eclipse app to keep your profiles and settings."),
    ReleasePage("Fixed in 1.3.2",
        "One press of OK or Play/Pause now pauses or resumes a movie or episode.\n\nPress Up from the buttons on a movie or series page to reach Read more, then OK to open the full description.\n\nThe player shows the poster of a series instead of a picture from the episode. Production companies without a logo show their name clearly."),
    ReleasePage("Sports, new in 1.3.1",
        "The new Sports tab shows schedules and live scores. Follow your teams, and open a game on one of your own channels."),
    ReleasePage("Live TV",
        "Direct channels reconnect on their own after a brief drop, and you can pause and rewind them. In full screen, press OK and hold −10s or +10s to scan.\n\nSigned-in profiles on the same account share Live TV sources and credentials. Editing or removing a source affects all profiles."),
    ReleasePage("Smoother and faster",
        "Scrolling is smoother in Home, Sports, the guide and Settings. The app is a smaller download."),
    ReleasePage("Movies and series",
        "The playback controls are just the icons now. Subtitles move above them while they are open."),
    ReleasePage("Discover, Library and Collections",
        "Discover previews artwork, ratings and details as you browse. Library has a sidebar for saved lists and watch status, and switches between wide cards and posters. Collections show your custom covers without a second logo."),
    ReleasePage("Appearance",
        "Eclipse opens with a new animation. Graphite is a new accent, and the color for new profiles and the app icon. Your profiles keep their colors, and an icon you picked stays. Update Eclipse on your other TVs before you sync a profile that uses Graphite."),
    ReleasePage("Source code and build instructions",
        "https://github.com/jaymjacinto/eclipse-tv/tree/release/1.3.2-1206"),
)
internal val eclipseReleaseNotes by lazy {
    releasePages.joinToString("\n\n") { it.title + "\n" + it.body }
}
