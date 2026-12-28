# Eclipse TV 1.3.1 (1203)

This release brings the betas and the Sports Hub previews to both update channels. It keeps the `com.jaymjacinto.eclipse.tv` package. Sign it with the existing production certificate. Nothing is published automatically.

The release build is optimized for the first time. `app/proguard-eclipse.pro` limits that to the interface code and the libraries that draw it. Everything an external plugin, saved data or a request can look up by name is kept as compiled, and nothing is renamed.

```sh
bash ./gradlew :app:assembleFullRelease -PeclipseUniversalOnly=true -PeclipseUnsigned=true
```

The build stops when `TRAKT_CLIENT_ID`, `SIMKL_CLIENT_ID` or `MDBLIST_CLIENT_ID` is missing. Set `ECLIPSE_WORKER` too, or sign-in recovery and TMDB artwork are off. Give Gradle a 9 GB heap.

## Before distribution

- Install it over 1161 on a TV with the same certificate. Check profiles, colors, playlists, history, tracking accounts and the chosen app icon.
- Open an external plugin and play from it. Connect Trakt, SIMKL and MDBList.
- Push the matching source to `release/1.3.1-1203` before the update feeds change. The release notes in the app link to it.
- Older versions report an unsupported backup for a profile that uses Graphite until they are updated.

# Eclipse TV 1.3.1 Beta 5 (1161)

This replacement starts from build 1159. It recreates the Discover and Library changes and the collection artwork fix using the published Beta 3 project, available implementation excerpts and the behavior of build 1160. The original build 1160 commit could not be recovered. This branch is for 1161 only.

## Verification

- In Discover, change catalogs, move quickly through posters, and open a title. Go back and check the selected poster. Check a catalog without artwork.
- In Library, expand and collapse the sidebar, switch between poster and wide cards, try each watch status, change filters and switch profiles. Check that Cloud disappears when the provider is disabled or disconnected.
- In Collections, check a custom cover with a logo and a fallback backdrop.
- Update an existing installation with the same signing certificate. Confirm profiles, saved lists, playlists and history remain available.

# Eclipse TV 1.3.1 Beta 3 (1159)

This candidate is for the beta channel. Use the existing production signing certificate and preserve the stable feed. The signing tool creates Ready-1159 with Eclipse-1159.apk and eclipse-beta.json. No automatic upload occurs.

## On-device checks

1. Open Collections with the remote. Move left and right, hold a direction, reverse it and press OK before the animation finishes. The folder that opens should match the latest selection. Switch up and down between Studios, Themes and Genres and return. Each group should retain its own selection. Repeat with reduced motion and animations off.
2. On the Settings dashboard, repeat Appearance → Accounts → System and reverse. Open Home & Collections → Layout, move to the last row, reverse, expand sections and test the controls inside. Run Quick settings → Frame check for a separate 30-second sample on each screen. Compare the same route and remote input with Beta 2 on the same hardware. The 16.7 ms percentage measures sampled frame durations, not presented FPS.
3. On trusted Wi-Fi, choose Settings → Live TV → Sources → Add a source → Scan QR code. Use the same page to send an M3U, an Xtream account and an XMLTV feed. After each successful submission the page clears the form and stays open. Check a duplicate and an invalid URL. Review the count and labels on the TV, select a draft to edit or remove it, then choose Save all. One batch is saved and Live TV refreshes when enabled. The save ends the session. Confirm the sources remain after restarting. Use demo credentials for testing.
4. Repeat and cancel before saving. Confirm the discard prompt. Let a session expire and confirm that already received drafts can still be reviewed. The five-minute limit starts when the QR server is created. This is local unencrypted HTTP. Only use trusted networks. The phone does not receive stored credentials. Signing in shares saved sources across account profiles.

## Changes

The collection row slides and fades as a group. A damped spring follows horizontal input and the active folder is looked up again on click. Automatic artwork proportions live with each slide. Selection writes are debounced by profile. Settings uses cached tile outlines and gradients, a shared scroll spring and bounded prefetch around common lists. The phone form now stages a bounded list of drafts for explicit approval on the TV, including a check for submissions arriving during approval.

# Eclipse TV 1.3.1 Beta 2 (1158)

This is an unsigned release candidate for the beta channel. Use the original application ID and production certificate. The update kit produces a signed APK and eclipse-beta.json. Nothing is published automatically. Leave eclipse-stable.json untouched. Build 1158 sorts after 1.3.1-beta.1. Internal builds with a plain 1.3.1 version name need a direct installation over the previous version. Keep the signing backup private.

## Testing scrolling on a TV

Open the top gear and choose Frame check. Return to the screen you want to measure. For each check use the same sequence of actions on the same TV. The monitor closes automatically after a 30-second sample and a short reading period. It can also be turned off from the gear. No samples are uploaded.

- First test Settings. Move through the dashboard with the remote, then open Playback. Scroll from the first item to the bottom and back. Try a single press, a held direction and quick reversals. Open an expandable section and verify that a switch toggles only once per press and that the next row stays visible.
- Repeat on Home while moving horizontally across cards, then vertically through several rows. Compare cold and warm artwork separately. Test Search, Discover, Collections and Library in separate samples.
- In Live TV, test Baby TV with all your sources enabled. Compare the current program with the header at each time boundary. Check the first load and a second visit after closing the app. Try an adjacent channel with several genuinely short programs. Repeat while preview video is playing.
- Verify that opening a movie and leaving the player still restores the correct display mode when automatic frame rate matching is enabled.

The percentage is the share of observed main-window UI frames with a total duration at most 16,666,667 ns. The p95 time is rounded up to a whole millisecond. Lower times are better. Missing samples refer to listener callbacks the system could not deliver. The readout excludes the first draw and does not measure separate dialog windows, physical panel presentation or video frame rate. Hz reports the display rate. Neither metric alone proves a sustained 60 fps. Keep the remote moving during the sample. Compare on the same refresh setting, resolution and channel with similar artwork cache conditions.

## Implementation

- Settings uses edge-aware scrolling inside the dashboard and its panes. The shared action and switch rows cache their outlines and apply the accent at draw time. The background is isolated from row focus paint. The Live TV settings skip transparent borders.
- Home and other screens using the shared media cards move expanding widths to measurement and trailer fades to the graphics layer. Redundant card layers and continuous z-order animation are removed. The startup fade only changes the splash layer until it finishes.
- On compatible Android 15+ devices, browsing requests a 60 Hz cadence if no other view preference exists and the current display is at most 60.5 Hz. The app restores the previous request on exit. Fullscreen video and trailers keep their own playback timing.
- Source order now determines guide priority for matching station IDs, independent of download completion. Later sources fill uncovered time. Compatible simultaneous listings can still add artwork, and real short programs can still be selected. The short opening preview is regenerated to avoid displaying legacy overlaps.
- The guide uses binary searches, a bounded cache for converted programs and visible-window lists. The current-time marker moves with the row gutters. Single steps animate near the viewport edge, while bursts and paging can jump directly to a destination. Narrow program blocks leave the title to the header.
- GuideWindowBenchmark.kt is a standalone Kotlin/JVM friend-module comparison of a 3,000-channel traversal using synthetic schedules. It checks result equality over four warmups and ten alternating samples. It excludes network access, rendering, image decoding and video. Use the hardware check above for actual scrolling.

# Eclipse TV 1.3.1 Beta 1 (1157) for Android TV and Google TV

This is an unsigned beta candidate. Keep the original com.jaymjacinto.eclipse.tv package and production certificate. The app and the signing kit use version 1.3.1-beta.1. The kit writes eclipse-beta.json only. Keep the stable feed unchanged. Users with an earlier internal 1.3.1 build should install the signed APK directly over the old app because a plain 1.3.1 sorts above its prereleases. Give the eventual stable release a higher version code.

## Playback and Settings

- Movies and series use a split control row over a dark gradient. Ten-second jumps flank play or pause. The gear swaps the utility controls for playback options. It stays reachable with the remote. Subtitles, audio tracks, chapters, episode navigation and party controls still depend on the active media and session.
- The player uses the poster already passed to playback. It requests a 56 × 84 dp thumbnail through the app image loader. Missing and failed images leave the title available. The player does not wait for artwork to give the remote focus.
- The controls now request focus when they become visible. The focus helper retries for a limited number of frames if the layout is still attaching. The timeline draws the buffered range, played range, chapter marks and playhead in one pass. The control buttons no longer observe every position change. Time formatting and badge matching use cached results. Live TV keeps its existing player.
- Settings draws the Totality crescent and flare from vector paths at the app window resolution. The accent glow is intentionally soft. This avoids enlarging a 640-pixel mask or decoding a full-screen bitmap. The TV chooses the app display resolution independently of the video stream.

## Beta acceptance checks on hardware

1. With a movie paused, open and dismiss the controls repeatedly. Try OK and the directional pad immediately. Try elapsed time past one hour, seek to both ends and check chapter marks. Verify the shorter track still displays both time labels.
2. With subtitles active, use a long episode title. Try a poster that loads, a missing poster and a failed download. Open audio, subtitles, chapters, sources, episodes and the gear. Check Back from stream information, intro skipping and Next Episode.
3. Check a 1080p TV and a 4K TV with different profile accents. Watch the edge of the crescent and the white flare as you move focus. Check that the cards and nested rows remain readable.
4. Repeat on a lower-memory streaming stick. Compare dropped frames, input latency and peak memory at the same playback position on the same device before widening the rollout. Test account restore on a second device separately.

## Build 1156

- The Totality logo uses the active profile accent in navigation, profile loading and Settings. The crescent lights up in the selected color while the flare and wordmark stay white. The Settings background uses the same eclipse behind the cards. Android launcher icons and banners follow the selected launcher variant.

- Settings → Connections → Media servers now opens the Jellyfin and Emby directory directly. Existing connections use the same repository. Add-ons and plugins are still in Home & Collections → Content & Discovery.
- Press Left in the guide to open Categories. Select Hide shortcuts at the top to reclaim five rows for provider groups. Show shortcuts reverses it. The choice is per profile on this device. If no provider groups are available, the shortcuts remain visible.
- Search, Quick settings, add-on and plugin managers, media server sign-in, dialogs and fields use charcoal. Main tabs retain a light profile tint. Intentional wallpaper colors, custom accent selections and artwork remain available.
- Verify on a TV with both a long and an empty group list. Collapse while All channels is selected, reenter from the grid, expand, open Search and return. Check that a selected provider remains accessible after a profile switch. Check server detail and Back, both sign-in dialogs, and Quick settings with light and dark accents.

## Changes carried forward from build 1155

- The Settings background follows the active accent. Settings cards and rows use charcoal with a tinted fill and bright outline for focus. Appearance can use original colors, the active accent or a custom tint. The profile picker and loading scene have color again. Home has a subtle accent wash.
- Guide spacing returns to about eight, seven and six rows with minimum heights of 32, 36 and 42 dp. The guide retains the previous improvements for rapid navigation and large channel lists.
- Automatic name cleanup keeps custom rules, guide IDs and original playlist records.
- Authenticated source sync starts automatically. First run merges this account's saved sources across profiles. Any profile can change shared provider credentials. Guests stay local. Sign-in recovery requires the one-time [Worker setup and tests](worker/Setup-Sync.md). Check these before distributing the update.
- The source record has a 96-source limit and an encrypted document limit of 64,000 characters. An oversized or failed save can leave local changes pending. Conflicting offline edits can create two entries. Review before removing the obsolete one.

## Other changes in 1.3.1

- Open **Settings → Live TV → Sources → XMLTV guides**. Press OK to expand or collapse the list. Playlists stay separate. Choose one feed for refresh, editing or removal. A failed feed keeps its last successful time and previously usable schedule when available. The count covers program records saved for station IDs mapped to the current lineup. Multiple versions of the same mapped station count once within that feed. Different feeds can cover the same programs. The importer reads a rolling schedule starting one hour back and extending 48 hours ahead, subject to its device protection limits.
- Open **Channels** for name cleanup, custom words, stray episode filtering, hidden channels and groups, personal groups and individual reset actions. Cleanup preserves guide IDs and original stream data. The On Demand option applies to VOD-labelled groups inside Live TV. Eclipse's separate movie and series browsers are unchanged.
- Open **Groups** for provider management, pinned shortcuts, playlist sections, group counts, icons, sort order, duplicate streams and numbering within a group. Hold OK in the guide for channel actions and alternative feeds where available. Metadata checks are disabled by default. Checking feeds while watching may use another connection.
- Choose **Guide & display → Background** for charcoal or a charcoal background tinted with your profile color. Focus and progress indicators use the current profile accent.
- Returning to Live TV can reuse the cached opening rows. Automatic guide refresh skips fresh feeds and combines updates to reduce repeated indexing. A saved selection remains visible when unlisted channels are filtered while starting up.
- Playback uses a dedicated HTTP connection pool and allows more headroom after a rebuffer. The target offset for supported live streams increases from 8 to 14 seconds. Actual delay depends on the stream. The player can switch to grouped alternatives on recovery. Automatic attempts stop after three retries. Recovery renews after 45 seconds of stable playback. Manual retry remains available.

## Credits

Channel name cleanup is adapted from [Nuvio + IPTV 1.2.0 by homelessbrian and contributors](https://github.com/homelessbrian/NuvioPlusIPTV/tree/2c61e92db639078bdbad7b241d884cb40e33d94a). The Channels and Groups controls follow the settings in that version and use Eclipse's profile and playlist data model. See LICENSE and LIVE-TV-PORT.md for licensing and earlier attribution. No endorsement is implied.

## Verification before public distribution

Use a separate test profile on the target device. Install over 1.3.0 using the same signer. Check existing data before changing any settings.

1. Enter the guide twice with the same playlist, then with network temporarily unavailable. Check the selection and first usable row. Try a profile with Hide unlisted channels on.
2. Expand XMLTV guides with several sources. Refresh one. Check a slow or broken source, then a successful recovery. Confirm other guides remain usable.
3. Test each shortcut with the remote. Move or copy a channel, restore a hidden group, check custom names and group-local numbers, then restart and revisit settings.
4. Test rapid switching and repeated preview/full screen transitions on the same device and network. Use the same channel for a sustained playback comparison against 1.3.0. Record time to first picture, interruptions per hour, seconds stalled and live delay. Include a high-bitrate stream and a provider limited to one connection. Verify automatic recovery stops on persistent failure.
5. Keep the original installation and backup until the upgrade, update feed and rollback plan have been checked. This source archive omits local SDK settings, production signing credentials and local service configuration.

## Earlier guide refresh benchmark

The included GuideRefreshBenchmark.kt runs as a Kotlin/JVM friend module against the full release Kotlin classes with the app's dependencies. Its previousGroups function comes from 1.3.0. The simulation starts with a populated schedule and four replacement feeds. Each feed covers a disjoint quarter of 13,058 synthetic channels. Each channel has eight programs. It compares the previous four successive matching and indexing passes with a single combined pass including per-source counts. It verifies the final schedule and index and alternates the order of the two simulations after four warmup pairs.

For ten samples on the build machine, the previous median was 49 ms and the new median was 16 ms. Individual samples ranged from 45 to 202 ms and 12 to 46 ms respectively. This is a narrow in-memory comparison, excluding XML parsing, I/O, UI rendering, stream startup and network performance. It does not imply the same improvement on a TV or when only one guide changes.

## Update announcements

Build 1158 includes a brief summary of the major changes since 1.3.0, including the account-wide impact of Live TV source edits. The beta manifest carries the boolean field `"important": true`. Starting with this client, omit that field or set it to false to make an ordinary release quiet. The update remains eligible for manual checks and existing automatic installation preferences. Older versions follow their own notification rules until updated.

For an important release add one brief message for that version code in EclipseReleasePolicy.kt and set the feed flag to true. Builds without a matching message skip the post-install announcement. A fresh installation skips it too. Check that an automatic installation with notices enabled displays the message once, and that disabled notices stay silent. Keep the details in the release notes.
