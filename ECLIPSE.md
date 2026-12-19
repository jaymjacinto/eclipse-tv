# Eclipse Preview 14.2 · Collection covers

Install Eclipse-14.2-Covers.apk over Preview 14.1. Application ID tv.eclipse.preview.cinema, version code 1099.

Static covers and focused animations use a centered crop so artwork reaches the card border without stretching. Artwork edges may be trimmed. Separate logo overlays retain their original fit. This change leaves the carousel spacing, focus outline, title labels, source order and Quick settings intact.

CoverChecks.kt compares five source sizes in the single-row and multi-row TV layouts using Compose ContentScale. On a TV check both focused and neighboring cards, including after an animated cover loads. Borders embedded in the image file itself may remain.

## Earlier changes

# Eclipse Preview 14.1 · Quick settings

Install Eclipse-14.1-Quick.apk over Preview 14. Package tv.eclipse.preview.cinema, version 1098.

On Modern Home, move Up into navigation and Right to the gear beside the clock. Press OK. Use Up and Down to switch rows. Left and Right change the current value. OK cycles forward. These four controls save immediately to the same preferences used under Settings → Appearance → Customize Eclipse.

- Cinema Mode sets the idle timer. It pauses while the panel is open.
- Artwork selects Auto, Performance, Balanced, Cinematic or OLED.
- Motion controls selected browsing transitions.
- Backdrop sets darkness for supported views.

Home card sizes opens the existing preview and save dialog. Customize Eclipse opens the full personalization menu. Back from either returns to the shortcut. Back from Quick settings closes the panel and requests focus on the gear.

For TV testing, verify remote focus with navigation auto-hide enabled, a long clock format, a custom accent and a second profile. Check that the selected Home title remains visible after closing. QuickChecks.kt tests direction and wrapping with CinemaRules.kt. A TV is required for physical remote testing.

## Previous changes

# Eclipse Preview 14 · Cinema Mode

Android TV and Google TV • tv.eclipse.preview.cinema • 1097 • signed test build

Install Eclipse-14-Cinema.apk as an update to Preview 13.1. Your player, profile sync and Xperience configuration are unchanged.

## Start here

Under Settings → Appearance → Customize Eclipse, choose Cinema Mode and a delay of 10, 20 or 30 seconds. It starts disabled. On Modern Home, focus a title, move out of the top navigation, and leave the remote idle. The selected title takes over the screen when no preview trailer is playing. Press and release a navigation key to dismiss it. The two-minute Ambient screen yields to Cinema Mode when enabled.

Home navigation can hide as focus moves into the rows. Up from the top row brings it back. Motion controls apply to selected browsing transitions, including artwork changes, the navigation underline and horizontal collection movement. Backdrop darkness and corners apply to supported browsing views. Density presets set the active profile's category sizes while retaining specific row overrides. The other new presentation settings apply to this TV. Startup animation and sound controls remain under Appearance.

## Browse

- Home uses larger title logos, ellipses for overflow when auto-scroll is off and a finish estimate based on remaining runtime where available. Continue Watching retains its episode badges and long-press menu.
- Collections remembers the last browsed folder ID per row and local profile. A–Z sorting applies inside rows only. Switch back to Xperience order to restore the configured order. Artwork follows the Preview 13.1 fallback rules.
- Movie and series details place metadata and a three-line expandable synopsis above the action buttons. Look for the larger portraits, season selector and episode progress. Available credits, ratings and recommendations depend on your provider.

## Testing

On a TV, check Up and Down around long descriptions, returning from Cinema Mode, profile changes, folder position after relaunch, playback, slow-loading images and performance. The three concept images use illustrative artwork. No sample titles or collections are included.

The Kotlin checks cover artwork fallback, row navigation, sizing presets, idle thresholds, motion timing and folder restoration. The source archive excludes the signing key. Use the existing shared Worker build instructions below.

## Previous changes

# Eclipse Preview 13.1 · Collection artwork

Install Eclipse-13.1-Artwork.apk over Preview 13. Package tv.eclipse.preview.cinema, version code 1096.

The carousel now displays the configured folder cover first and fits it inside the card to keep the edges visible. Wide or square covers may have margins. If the cover is absent or fails, the card tries the folder backdrop, then the collection backdrop. The logo can appear over fallback art. A folder label remains if no artwork loads. The full-screen background uses its own list of images, beginning with the folder backdrop.

When a folder has an enabled focus animation, leave it highlighted for 300 ms to request the animation over the static art. Low-memory TVs and Performance mode keep the still image. No collection data is edited and no stock covers are added. A gradient built into the supplied cover will still appear.

Check Action, History and Romantic Comedy against the covers configured in Xperience. No profile reset is required. Run CollectionArtChecks.kt with CollectionArt.kt and ArtworkCandidates.kt to check URL ordering, fallback and animation eligibility.

## Earlier changes

# Eclipse Preview 13 · Android TV and Google TV

Install Eclipse-13-Polish.apk as an update to Preview 12. Package tv.eclipse.preview.cinema, version code 1095. This is a signed preview build.

## Changes

- Modern Home has a revised artwork gradient, more room above Continue Watching and slimmer progress bars. The active profile avatar appears beside the clock. A short underline indicates the current tab and a longer white underline follows remote focus.
- Collections stays next to Home and uses your saved folders. Each group keeps its own carousel. The last group is saved locally by profile number. Larger angled cards and a crossfading backdrop use the artwork supplied by your profile. No service artwork or sample content from the concept art is bundled.
- Profiles keeps the vertical list and plain logo. The active profile shows Last used. Focus adds an outline and a slight avatar zoom.
- Quick settings are under Settings → Appearance → Customize Eclipse. Performance is the former Lite artwork preset with reduced effects in Collections. Low-memory devices also skip those effects. The playback UI is unchanged.

## TV checks

1. Open Home. Check the avatar and move focus across the navigation bar. Check long descriptions at your preferred card sizes.
2. Open Collections and move across and between two rows. Reopen the app and check that the last group returns. Switch profiles to check separation.
3. Compare Performance and Auto under Customize Eclipse. Check navigation and playback on the target TV.

The included EclipseChecks.kt and CarouselChecks.kt exercise sizing, artwork choice, low-memory defaults and carousel navigation. Screen layout, performance, remote focus and sign-in require device testing. The source archive excludes signing credentials. For the shared metadata service supply the eclipseWorker property described in the earlier notes.

## Previous release notes

# Eclipse Preview 12 · Collection rows

Android TV and Google TV • tv.eclipse.preview.cinema • 1094

Install over Preview 11. In the Modern navigation bar, Collections follows Home. Every nonempty collection from the active profile appears as a separate carousel with its saved title and folder order. Unnamed rows use a numbered heading. This view adds no sample content and does not modify your Xperience data.
Home omits collection rows, including pinned rows. The Collections tab reads the original profile data independently.


- Press Left or Right to browse folders within the current row. The counter applies to that row only.
- Press Down or Up to switch collections. Each row keeps its own position. Up on the first row returns to the Modern navigation bar.
- Press OK to open the selected folder.
- With multiple collections, the next row peeks into view. A single collection keeps the larger cards.

CarouselChecks.kt and CarouselWindow.kt can be compiled together with Kotlin/JVM. The checks cover row labels, short lists, wraparound, independent positions and collection reordering. Physical TV focus and sync still need on-device testing.

## Historical release notes

# Eclipse Preview 11 · Collections

Android TV and Google TV • tv.eclipse.preview.cinema • 1093

Install as an update over Preview 10. Select Collections between Library and Settings in the Modern top bar. This tab replaces Picks. Home sizing, the player and shared TMDB configuration are unchanged.

## Using the carousel

- Add folders in Xperience for the same account and profile. Reopen the app for startup sync after editing. The carousel reads the profile's existing Collections store, including locally imported folders. It never seeds examples or changes remote configuration.
- Folders appear in stored order across groups. Left and Right move between them. OK opens the original folder detail view. Up returns to the Modern top bar. Five or more folders wrap around, while smaller lists stop at the ends.
- For the closest match to the concept, use a hero backdrop and transparent title logo. The portrait display crops background art. If a logo is absent, Eclipse can use the folder cover over the backdrop or show the title. Actual artwork comes from your configuration.
- Low-memory TVs use instant movement and skip the extra backdrop, glow and reflections. Other TVs use a 185 ms transition and a delayed backdrop.
- Sync retains local collections if the remote list is empty. To remove a stale folder, use the existing Collections management screen. This preview does not change sync or deletion behavior.

## Checks

CarouselChecks.kt runs alongside CarouselWindow.kt with Kotlin/JVM. It covers empty lists, short lists, negative positions, wrapping and the seven-slot rendering bound. Test focus, artwork, profile switching and playback on a physical TV before release. Use the Gradle property described below for the shared metadata Worker. Signing credentials are excluded.

## Previous release notes

# Eclipse Preview 10 · Cinematic Home

Android TV and Google TV • Eclipse 10 Cinema • tv.eclipse.preview.cinema • 1092

Install alongside Preview 9. The previous test signing key was unavailable. Local preferences do not move automatically. Sign in to the existing Nuvio account to access cloud profiles. Keep your older installation until you have checked the new one.

## On the TV

1. Open Home in the Modern layout and let the catalogs load.
2. Go to Settings → Appearance → Cinematic Home. Choose a category or a loaded Home row on the left. Move right and press OK on a size. The sample artwork updates immediately. This is a scaled preview and actual dimensions depend on your layout and poster shape.
3. Move up to Save to apply to the current profile on this TV. Back or Cancel discards pending edits. Inherit clears an individual override. Reset all restores the original Preview 10 sizes in the preview until saved.

Movie banners start 35% larger than Preview 9. Series and Continue Watching start 20% larger. Continue Watching also controls Upcoming. The sizing panel applies to Modern Home only. The other home layouts retain their own sizing. The mint border and short focus zoom are suppressed on fast scroll for catalog tiles. Default sizes assume the Modern landscape setting for movies.

Picks in the top bar opens catalog browsing with type, genre, runtime, shuffle and new releases. Spotlight ranking and the history-based exclusions have been removed. The four player screen and overlay files match Eclipse Preview 6. The Preview 7 floating controls, format overlay, seek preview and changes to subtitle selection have been reverted. Smart Play and shared TMDB remain.

## Rebuild

Use the Preview 9 instructions below for shared TMDB. Supply the chosen production Worker origin as a Gradle property. A signing key is intentionally excluded. Do not distribute secrets with the source. Earlier build numbers, package names and installation instructions are historical.

# Eclipse 9 Test · Shared TMDB · build 1091

This build updates Eclipse 8 Test. Use Android's Update option. Keep Preview 7 installed separately if you still rely on local data there. The production Worker is already configured in this build. No viewer API key is needed.

Check Settings → Integrations → TMDB. New profiles default to enrichment and credits enabled. Existing explicit profile choices are preserved. To test, enable both settings, reopen Home Alone (1990) and scroll to Creator and Cast. Reopen Spotlight separately. Catalog cards can still depend on the artwork supplied by installed add-ons.

TMDB requests include title IDs, language and metadata queries. They pass through the project's Cloudflare Worker. The TV loads TMDB image URLs separately. This product uses the TMDB API but is not endorsed or certified by TMDB.

The included Worker code is the fixed version. The request service is publicly accessible and shares usage limits. Monitor usage, set rate limits and review distribution terms before wider release. Signing credentials and the TMDB secret are excluded. To rebuild using your own endpoint, follow the next section. Prior setup notes below describe other build modes.

# Eclipse 9 · Shared TMDB setup

See worker/Eclipse-Setup.md for the Cloudflare dashboard steps. Test the deployed service at its root, then build with the public origin using the same signing configuration as Eclipse 8 Test.

```sh
bash gradlew :app:assembleFullDebug -PeclipseWorker=https://eclipse-tmdb.YOUR-SUBDOMAIN.workers.dev
```

Replace the example with the lowercase production URL. The shared build hides personal key setup, strips API keys from requests, and enables enrichment by default unless a profile has an explicit setting. Existing profiles may need Settings → Integrations → TMDB → Enable TMDB Enrichment and Credits switched on. No secret belongs in Gradle. Run node worker/check.mjs for offline Worker checks. Without the property the build uses the per-TV mode below.

# Eclipse 9 Test · Android TV · December 18, 2026

This is an update for Eclipse 8 Test. Keep the installed version and choose Update. Preview 7 is a separate package. The test application ID is tv.eclipse.preview.test8 and the version code is 1091.

## TMDB on a shared TV

Open Settings → Integrations → TMDB → TMDB access. Enter a v3 API key or API Read Access Token and choose Test and save. Eclipse validates the credential against the TMDB configuration endpoint. A successful save enables enrichment and credits for the active profile. Other profiles share this installation's credential and can turn on enrichment separately. Reopen the title after setup. Credits and portraits depend on available metadata.

Eclipse stores the credential encrypted with Android Keystore on this installation. It is not part of Nuvio profile synchronization. To remove it, open TMDB access and choose Remove key. Each separate installation needs its own configuration for TMDB features. The APK contains no shared TMDB credential. Do not commit API keys, tokens or signing keys. Use a separate authenticated service for a future managed project credential.

AccessChecks.kt is a standalone JVM check for request construction using synthetic credentials. It sends no live requests.

This product uses the TMDB API but is not endorsed or certified by TMDB.

## Earlier build notes

# Eclipse 8 Test · Android TV · December 18, 2026

This separate test app uses tv.eclipse.preview.test8 (1090). Keep Preview 7 installed. Local data and profiles do not transfer between apps. Signing into the same Nuvio account may sync changes. Avoid deleting profiles or changing settings on the server when testing.

* Profiles retain the vertical list. A static Eclipse wordmark replaces the scenes. Stored profile backgrounds are left untouched.
* Spotlight replaces Picks. Cards try backdrops, banners and posters across matching catalog IDs in the active profile. They retain the title if every source fails.
* Details includes name-only directors and actors. For missing or failed portraits, enable Quick → Wikipedia portraits before opening a title. This option is off by default and applies to this installation. It sends credit names to English Wikipedia and loads thumbnails from Wikimedia. Namesakes can be ambiguous. Missing images retain initials. This test build does not include attribution for individual photos. Review attribution and provider terms before distribution.
* For a remote check, open Home Alone and compare its director and three leads. Open Spotlight from a synced profile, move through several cards, switch profiles and repeat. Check that moving from Spotlight to Settings takes one press when both tabs are available.

Use JDK 21 and the Android SDK versions below. Build with bash gradlew :app:assembleFullDebug and a local signing configuration. The optional -PeclipseSideBySide=false selects the original application ID and requires the original signing certificate to update Preview 7. No signing keys are included.

## Previous versions

# Nuvio Eclipse • TV preview 7

An independent Android TV fork of [Nuvio TV 1.1.1](https://github.com/NuvioMedia/NuvioTV/tree/1.1.1). Upstream code and credits are preserved. See LICENSE. Eclipse modifications dated December 18, 2026 are listed in ECLIPSE-CHANGES.txt.

## Install and explore

Install Nuvio-Eclipse-Preview-7.apk over Preview 6, 5.1, 5, 4, 3, 2 or 1 using Android’s Update option. All use tv.eclipse.preview. Keep your existing version installed if the update is refused. The separate official Nuvio app has its own data.

For the 01 Eclipse layout, use Modern, enable Eclipse top navigation, and keep the collapsed menu visible. The Home bar shows the current section and a clock. Turn off Eclipse top navigation to use legacy navigation. The local profile picker remains available without cloud sign-in.

### Preview 7

Playback controls float above the bottom edge. Sources is immediately to the right of Play. The top strip shows available format data and reported video bitrate, which can differ from connection speed. Press Left or Right on the timeline to see the target time. A frame preview can appear on supported local file and content URIs on Android 8.1 or later after a short pause. Network streams use time only. Under Subtitles → Style, Classic, Cinema and Large print change size, color, weight and outline.

Details uses a darker fade for titles without logos. Play, Watchlist and Trailer are labeled where available. Focus an episode for its description. Settings → Appearance → Eclipse opens profile and playback preferences. Motion and the optional startup chime apply when the startup splash is enabled. The sound is off by default. See RELEASE.md for channel settings and distribution notes.

### Preview 6

Profiles uses a vertical menu. Move up and down, press OK to open a profile, or use Edit profiles. The astronaut, forest and monster scenes are included in the APK. Auto uses an eligible assigned background when available and otherwise rotates the bundled choices in profile order. To pick a specific scene for the active profile, open Home → Quick → Profile scene. Scene and accent settings are local to this TV and profile ID. The accent applies to Eclipse controls. Nuvio avatars and PINs are separate from scene choices.

Spotlight is beside Picks in the Eclipse top menu. It ranks loaded catalogs using genres from Continue Watching and known watched movies, plus IMDb ratings. If history is empty, ratings provide a starting point. Select Any mood to find mood filters, Hidden gems (at least 7 with up to 50,000 reported votes), or Top rated. Finish by limits results to movies with known runtimes before the next selected time. Cards changes the number shown across Picks or Spotlight for the current session.

Quick → Smart Play preferences are TV-wide. Match TV weights labels against Android display reports, without guaranteeing codec support. Remember source favors the last add-on to render a first frame with the Android player. Size limits apply to known sizes in decimal GB. The language preference ranks text labels, not track selection. Existing player settings control audio tracks, source selection and auto-skip. Timing estimates exclude buffering. No thumbnail extraction or automatic online update is included in this preview.

### Preview 5.1

The avatar picker resolves relative catalog entries against the active server’s public avatar bucket when a separate image host is not configured. Cached entries use the same resolver. Image failures show a name in the picker and an initial on the profile. No profile reset is required.

### Preview 5

From the first poster row, press Up for navigation. Select a poster to open details. Home shortcuts have been removed. On Home, Quick opens device settings. The artwork modes and Smart Play preferences are shared across local profiles.

### Nuvio cloud

Use the setup screen or Settings → Account → Sign in with QR. Complete the prompt on your phone. This debug variant uses the public client configuration documented at https://nuvio.tv/docs/server-api. Local profiles are available without a cloud account. This package does not contain a user session. A real account login has not been completed during packaging.

### Picks

Open Picks for a full-screen browser. Move across the five landscape tiles to change the backdrop. The catalog, type, genre and runtime controls filter loaded titles. Select a catalog for its Row shape preference. New uses loaded catalogs labelled New, Latest or Recent. Tonight’s pick lets you narrow by genre and movie duration. Pick for me and Shuffle open a random matching title. Back closes a filter before closing Picks. Cinema toggles a three-second introduction before movie playback. The artwork, logos, descriptions and ratings depend on add-on metadata.

### Quick settings

Ambient mode is optional and rotates available background images after two idle minutes on Home. Smart Play requires autoplay in Playback. First stream mode applies preferences to available results. 4K, Dolby Vision, HDR and Atmos are ranked in that order when enabled. Skip rules use the text of stream labels. Existing resume, binge and manual choices may take priority. Retry source is opt-in and can switch once after an eligible player error when a matching cached HTTPS alternative is available. Playback engines are unchanged. The pause screen estimates finish time from remaining duration and playback speed.

## Preview 1 features

Use the full debug variant. Its application ID is `tv.eclipse.preview`. Android stores its accounts, permissions and add-ons separately. The upstream in-app updater is disabled. No additional Live TV integration is included. Nuvio services that require developer credentials may be unavailable in a local build. Only install add-ons you trust.

Select Modern under layout settings. A new profile defaults to wide movie rows, portrait series rows, full-screen backdrops, and clear logos where provided. Existing synced preferences can override defaults. Under Poster Card, try Eclipse mixed rows and Eclipse home backdrop. Disable mixed rows to use catalog artwork shapes. Continue Watching retains its own styling controls.

| Backdrop mode | Maximum image request | Fade |
| --- | --- | --- |
| Auto | Lite on low-RAM devices or memory class up to 128 MB, otherwise Balanced | Follows mode |
| Lite | 1280 × 720 | None |
| Balanced | 1920 × 1080 | 180 ms |
| Cinematic | 3840 × 2160 on standard devices, Balanced on low memory | 260 or 180 ms |
| OLED | Black gradients with Auto sizing | Auto |

This device-wide control only affects the Modern home backdrop. The actual request depends on the viewport. Video quality is unchanged. For a small streaming stick, try Auto first. Focused trailer playback and poster expansion default to off.

## Rebuild

Use JDK 21, Android SDK platform 36, build tools 35.0.0, NDK 29.0.14206865 and CMake 3.22.1. Set ANDROID_HOME and use the included Gradle wrapper. The full debug variant reads its signing configuration from the environment. Use a local test keystore and keep its credentials private. A different key cannot update an existing installation signed by the preview key.

```bash
export NUVIO_RELEASE_STORE_FILE="$HOME/eclipse-preview.p12"
export NUVIO_RELEASE_KEY_ALIAS=eclipse
read -rsp "Local keystore password " NUVIO_RELEASE_STORE_PASSWORD
export NUVIO_RELEASE_STORE_PASSWORD
export NUVIO_RELEASE_KEY_PASSWORD="$NUVIO_RELEASE_STORE_PASSWORD"
# Only generate this once
if [ ! -e "$NUVIO_RELEASE_STORE_FILE" ]; then
  keytool -genkeypair -keystore "$NUVIO_RELEASE_STORE_FILE" -storetype PKCS12 \
    -storepass:env NUVIO_RELEASE_STORE_PASSWORD -alias eclipse -keyalg RSA \
    -keysize 2048 -validity 10000 -dname "CN=Eclipse TV Preview"
fi
./gradlew --max-workers=1 -Pkotlin.compiler.execution.strategy=in-process :app:assembleFullDebug
```

The universal APK is in app/build/outputs/apk/full/debug. This checkout does not include app signing keys, passwords or local.properties. README-UPSTREAM.md describes official Nuvio. Building a release variant uses upstream application IDs and is outside this preview.

## Validate

With a standalone Kotlin compiler, run the following from this folder.

```bash
kotlinc app/src/main/java/com/nuvio/tv/ui/screens/home/EclipseLayout.kt EclipseChecks.kt -include-runtime -d checks.jar
java -jar checks.jar
```

On TV, check cold launch, profile selection, navigation across and between movie and series rows, card focus after returning from details, add-on loading and playback. Check a title without a logo and a catalog with no backdrop. Compare Lite and Balanced while moving quickly. No hardware frame rate is claimed.

Preview 2 changes the profile selection flow, navigation, catalog browsing, movie information, pause branding and Play action. Playback engines remain upstream. This preview has not been run on a physical TV during the build. Alternate themes and launcher icons can retain upstream styling.
