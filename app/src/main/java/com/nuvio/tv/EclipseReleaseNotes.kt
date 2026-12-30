package com.nuvio.tv

internal data class ReleasePage(val title:String, val body:String)

internal val releasePages = listOf(
    ReleasePage("Eclipse TV 1.3.3",
        "Install it over your current Eclipse app to keep your profiles and settings. Update Eclipse on all your TVs, so that settings sync works the same everywhere."),
    ReleasePage("Live TV in 1.3.3",
        "Fixes channels that jumped back a few seconds, and shaky connections buffer less. Very large guides load, and guide downloads leave room for the channel you are watching.\n\nWhen you leave Eclipse, it gives its connection back to your provider, so your other devices can use it. Provider connections in a source's settings shows how many devices your provider allows.\n\nProgram art is shown whole. When the guide has none, Eclipse now looks up a poster by the show's title at Cinemeta, TVmaze and TMDB. You can turn that off in Settings > Live TV > Program artwork."),
    ReleasePage("Menus and settings in 1.3.3",
        "The top menu shows full names on smaller TVs. Live TV settings are regrouped. Anything you hide with Manage visibility can be shown again, and categories have it too.\n\nAppearance syncs again when two TVs changed the same setting: the later change wins."),
    ReleasePage("Safer in 1.3.3",
        "Phone setup pages have a private address. Eclipse asks before a link from another app installs an add-on. Plugin code only downloads over a secure connection or from your home network."),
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
        "https://github.com/jaymjacinto/eclipse-tv/tree/release/1.3.3-1222"),
)
internal val eclipseReleaseNotes by lazy {
    releasePages.joinToString("\n\n") { it.title + "\n" + it.body }
}
