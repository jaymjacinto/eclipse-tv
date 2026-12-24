package com.nuvio.tv

internal data class ReleasePage(val title:String, val body:String)

internal val releasePages = listOf(
    ReleasePage("Eclipse TV 1.3.1 Beta 5",
        "This build replaces Beta 4. Install it over your current Eclipse app to keep your profiles and settings."),
    ReleasePage("Discover",
        "Browse posters and preview artwork, ratings and details. Press OK for details or hold OK for options."),
    ReleasePage("Library",
        "Switch between wide cards and posters. Use the sidebar for saved lists and watch status. Collapse it for more space. Cloud appears only when enabled with a compatible provider."),
    ReleasePage("Collections",
        "Custom covers keep their own artwork without a second logo."),
    ReleasePage("Source code and build instructions",
        "https://github.com/jaymjacinto/eclipse-tv/tree/beta/1.3.1-1161"),
    ReleasePage("Live TV",
        "Signed-in profiles on the same account share Live TV sources and credentials. Editing or removing a source affects all profiles."),
)
internal val eclipseReleaseNotes by lazy {
    releasePages.joinToString("\n\n") { it.title + "\n" + it.body }
}
