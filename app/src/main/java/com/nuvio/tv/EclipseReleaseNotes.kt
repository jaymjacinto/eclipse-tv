package com.nuvio.tv

internal data class ReleasePage(val title:String, val body:String)

// The installed reader and the download feed use the same copy, including offline.
internal val releasePages = listOf(
    ReleasePage("What’s new in Eclipse 1.3",
        "Live TV brings your channels, program guide and player together. Browse the schedule while your channel keeps playing, choose which groups appear and adjust the guide for your TV.\n\nThis release also reduces startup work and memory use during browsing. Reopen these notes anytime in Settings → About."),
    ReleasePage("Connect your TV service",
        "Go to Settings → Live TV. Turn on Show Live TV and open Sources. Add an M3U playlist or sign in with Xtream Codes. If your provider supplies a separate guide, enter its XMLTV address.\n\nAlready connected? Keep your existing sources. Use Updates → Refresh guide now to request fresh listings."),
    ReleasePage("Browse without switching",
        "Move through the schedule to see program details. Your preview stays on the channel you tuned until you press OK to watch another one. Hold OK for channel options.\n\nSearch, Favorites, Recent, All channels and Live & upcoming stay above your provider groups. Open the sidebar to jump between them."),
    ReleasePage("Make the lineup yours",
        "In Channels & groups, open Manage provider groups. Select several groups to move or hide together. Restore hidden groups from the same settings section.\n\nHide unlisted channels removes the whole row if there’s no current program. Turn it off to see those channels again. Your favorites and playlist stay intact."),
    ReleasePage("Read the guide from the couch",
        "Open Guide & display to preview Compact, Standard and Comfortable rows. Change text size, show channel numbers or choose a logo size. Pin the sidebar if you switch groups often.\n\nChoose Profile accent to match your color or switch to Charcoal for a neutral background."),
    ReleasePage("More ways to find posters",
        "Eclipse checks your guides for matching artwork from other airings and skips broken links. Live labels and episode numbers no longer get in the way of title searches.\n\nIn Sources, open Guide artwork coverage to see how many listings include images. Large guides now keep current listings first."),
    ReleasePage("Where posters come from",
        "Program artwork can use pictures from your guide first. If a poster is missing, enabled Cinemeta, TVmaze and TMDB lookups share titles or IDs with those services. A match isn’t always available.\n\nIn Guide & display → Program artwork, control each source, preload nearby posters or clear saved images."),
    ReleasePage("Watch with the remote",
        "With controls closed, Up and Down change channels. Left opens the compact guide. Right returns to the previous channel. Press OK for controls, then move Left or Right to choose an action.\n\nBack closes the open panel first. Press Back again to return to the full guide."),
    ReleasePage("Control the picture and sound",
        "Choose audio and subtitle tracks when available. Fit shows the whole picture, Zoom crops to fill and Stretch changes the proportions. They can look identical if the picture already fits.\n\nPause and seeking depend on the stream. Use Go live to catch up when watching behind the live broadcast."),
    ReleasePage("Less work while you browse",
        "Eclipse skips a startup wait for unused diagnostics. The guide reuses its channel index, stops outdated searches and builds display details as results come into view.\n\nCached images stay visible during background checks. A limit on those checks keeps long browsing sessions from building an unlimited list of image addresses."),
    ReleasePage("Home and profile settings",
        "Home keeps the extra options button on Continue Watching and clears it from ordinary featured titles. Your artwork, animations and layout choices are preserved.\n\nUse Live TV → Eclipse Sync for this profile’s favorites, groups and preferences. Add your playlist separately on each TV.")
)
internal val eclipseReleaseNotes by lazy {
    releasePages.joinToString("\n\n") { it.title + "\n" + it.body }
}
