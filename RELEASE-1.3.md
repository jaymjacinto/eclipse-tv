# Eclipse TV 1.3.0

The official Android package is `com.jaymjacinto.eclipse.tv`, build 1152. The private release candidate uses `tv.eclipse.preview.art130`, build 1151. It installs beside RC1 and official Eclipse, with separate data. Its updater is disabled. Keep the preview package out of the production feed.

## Build and distribution

Use the existing Gradle setup and public integration configuration for Trakt, SIMKL, MDBList and the Eclipse metadata relay. Keep signing material outside the source tree. Build the universal APK with `gradle :app:assembleFullRelease -PeclipseUniversalOnly=true -PeclipseUnsigned=true`. For a test build, use the preview flag `-PeclipseUiPreview=true` and your test signing configuration instead. Only the original preview certificate will update an existing preview.

The official APK must be signed using the original Eclipse TV release key. Verify the package name, version, signer and the digest of the completed APK before changing the stable feed. Release notes are embedded in EclipseReleaseNotes.kt. The update feed uses the same text and must fit in the existing 4,000-character reader. The downloaded app displays the pages after an upgrade on Home and on request under Settings → About. Existing versions control their own download and installer screens.

## Performance and regression checks

- Start from an existing profile. Confirm Home keeps its backdrop, artwork and animations. Try repeated switches between Home, Collections and Live TV.
- Search for a broad term, erase it and type another. Change categories during a search. Confirm the last query wins and number overrides, program titles, favorites and hidden groups behave as before.
- For a large playlist, measure cached time to first focusable guide row separately from provider refresh and first video frame. Compare like-for-like builds on the same TV. Repeat with a missing guide and a slow provider.
- During a refresh, disable and re-enable Live TV. Check channel loading, poster fallback and the last position. Watch a preview past the device’s ambient timeout and repeat in full screen.
- Verify a real production upgrade on a spare device before publishing. Open the notes with the remote, dismiss them, relaunch and reopen from About. Confirm a failed transfer can be retried and a bad signature is rejected.

Run the live tests including Eclipse13Test and the independent ReleaseChecks.kt checks when changing these paths.


## Live TV artwork in RC2

1. In Settings → Live TV → Sources, add any extra XMLTV feeds as separate sources. Open Guide artwork coverage and refresh the guide. Each source reports direct image links in active and retained listings. These are link counts, so an unreachable image can still be counted. Recovered and third-party images are excluded. A failed refresh is labeled separately from an empty source.
2. In Guide & display → Program artwork, keep Use EPG artwork enabled. The current program has priority. The app also checks matching stations and other airings for series art. A failed link is skipped for five minutes. Clear saved posters to reset this cooldown sooner. For an upgrade, refresh once to replace snapshots made with the older importer.
3. Cinemeta, TVmaze and TMDB are optional. When enabled, they can receive cleaned titles or identifiers. Turn on preloading only if you also want nearby programs looked up. If a title is ambiguous, the app may leave the placeholder in place.
4. Existing relays that accept IMDb IDs can use the TMDB find route. TMDB searches by title require the revised worker/Eclipse-Worker.js on the configured relay. Keep the existing secret. The worker change is independent of guide matching, Cinemeta and TVmaze. Run node worker/check.mjs before deploying.
5. Test the guide and full-screen player with a slow connection, broken poster, missing guide, a switch between profiles and fast repeated D-pad movement. Confirm a late image never replaces the current program. Verify the saved map after relaunch. The source archive excludes signing material and personal guide data.

### Reproducing the three-guide check

Replay uncompressed XMLTV through guide() for 2026-12-22T16:43:00Z using snapshots of epg2.xml.gz, epg6.xml.gz and epg15.xml.gz from ferteque/Curated-M3U-Repository. Public files rotate, so later snapshots may differ. Build one synthetic stream per lowercased station ID in that order. Merge with channels(), filter .us stations on air and call PosterGuide.candidates() on their selected program. In this host replay 654 of 2,160 U.S. listings had a recovery candidate, with no direct program links on those selected listings. A link does not establish accuracy or availability on any particular TV. The TV's actual channel IDs, assigned guide, configuration and network affect results.
