# Eclipse Live TV 1.3.0 Preview 4

December 21, 2026 • Android TV / Google TV • build 1137 • tv.eclipse.preview.live130

This preview replaces the previous Eclipse guide and dedicated player. It keeps the existing Eclipse profile and playlist settings. Standard Eclipse remains a separate installation.

## Source and permissions

Based on [Eclipse Live TV Preview 3](https://github.com/jaymjacinto/eclipse-tv/tree/273b62d2e5ba1f49bfd0f2763094894a3e7f4d93) and [Nuvio + IPTV by homelessbrian and contributors](https://github.com/homelessbrian/NuvioPlusIPTV/tree/57afe08f4d6f61be34882eaf03e5fd8f5ccb0187). Both projects use the GNU General Public License version 3. The license is included in LICENSE. This is an independent Eclipse adaptation. No endorsement is implied.

The integration uses the standalone Live TV kit in the above upstream revision. The imported Kotlin files in app/src/main/java/com/nuvio/tv/livetv contain the guide, shared UI components, player screen, playback controller, Live TV models, catch-up URL helpers and portions of the view model. The two PlayerView layout resources are adapted for Eclipse. The Live TV view model now connects those screens directly to Eclipse's per-profile storage and indexes. The companion kit's other screens, extra services and Google Drive integration are excluded. Only Live TV uses the new playback controller.

## Changes in this build

- Use one Media3 player for the guide and full screen. Pressing OK on a channel tunes it. Moving the selection leaves playback alone.
- Preserve Eclipse's M3U, Xtream and XMLTV importers, encrypted source vault and encrypted cache. Reuse channel keys for favorites and recent channels. The first 25-row snapshot is created after pausing on a selection in the complete guide. That snapshot includes up to six feeds and 16 near-term programs per channel.
- Read the small snapshot for an enabled profile locally. The guide continues to load the complete directory, listings and updates separately. For a new source, a partial first batch can appear while parsing continues. Network speed and server authentication still affect the first import. No IPTV service is bundled.
- The left panel contains Search, Favorites, Recently watched, All channels and groups. Search stays in Live TV. Long-press OK on a channel for options. Hidden categories can be restored under Live TV settings, Channels & groups.
- Press OK in full screen for information. Press OK again or hold OK to open controls. Left opens channels, Right switches to the previous channel, and Up or Down changes channels. Back dismisses the active layer before returning to the guide. Seeking and language options depend on available streams.
- Automatic recovery tries up to three reconnects per failure sequence, including available alternate feeds. OK can retry manually.
- The kit retains its original guide layout with the top inset required by Eclipse. A separate visual redesign is deferred.

## Building a preview

Use the Gradle wrapper with JDK 21, Android SDK platform 36 and build tools 36.0.0. The command below uses the project's bundled decoder AAR and the local Android debug signing key. Your key will differ from the distributed preview key. Private keys and developer-specific service properties are excluded. See local.example.properties for optional configuration.

```sh
CI_USE_DEBUG_SIGNING=true bash gradlew --configure-on-demand :app:assembleFullRelease \
  -PeclipseUiPreview=true -PeclipseOfflinePreview=true \
  -Pkotlin.compiler.execution.strategy=in-process --max-workers=3 \
  -x lintVitalFullRelease -x lintVitalAnalyzeFullRelease -x lintVitalReportFullRelease
```

Only preview metadata was bumped. Release publishing and the update feed were left untouched. Historical Preview 3 results in LIVE-TV-QA.md apply to that earlier build.
