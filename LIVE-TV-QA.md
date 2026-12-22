# Live TV • Preview 3 test record

Build 1136 • tv.eclipse.preview.live130 • 165,333,770 bytes • ARM64, ARMv7, x86 and x86_64

APK SHA-256 `52cb35daaa8cd3d85520b000263ea6a91d87b4eb1ee2b1f675d735049a17f791`

Preview certificate SHA-256 `19c336036b070088964ac7134e68ccdeee89397969aa48063b6dd8a9c8e788ba`

This evaluation build uses the Live Preview signer. It installs separately from stable Eclipse TV. The update feed has not changed.

## Findings and changes

- Preview 2 kept its parsed lineup and guide only in memory. The new implementation stores encrypted SQLite snapshot pages separately per profile and source. It publishes channels before restoring listings. Channel and XMLTV jobs are separate and retain previously loaded data on failed requests. Disabling Live TV cancels ongoing provider work.
- Matching, sorting and group construction move off the UI thread. Large groups have lookup indexes. The guide renders a window of visible rows and a two-hour timeline. Imported data still resides in memory. Refresh intervals and equality checks reduce repeat work, but a due refresh can still download an unchanged response.
- The old hold handler depended on repeat events and could open channel actions for a highlighted category. Timed selection and native long-press handling now distinguish channel, category and future program actions. Focus changes cancel pending selections.
- The 450 ms preview delay could affect explicit playback. A shorter preview delay now ends immediately on expansion. Fullscreen playback uses the existing player where possible and supports manual retry.
- The wordmark used to fade based on navigation focus. The original asset now stays in the bar whenever the bar is visible.
- No corresponding crash dump or stack trace was available. The recording did not show an application crash. The cause of the reported exits is undetermined. Review focused on Live TV, player lifecycle, profile storage, navigation, settings, sync and selected blocking operations. It was not an exhaustive app audit.

## Host measurements

Median of three independent process medians, in milliseconds. Run order was 2, 3, 3, 2, 2, 3 on a shared build host. The synthetic fixture had 20,000 channels and 120,000 programs. Four warmups per operation. All checksums were 237893957. These are JVM CPU measurements excluding disk, network, rendering, fixture creation and decoding video.

| Operation | Trials per process | Preview 2 | Preview 3 |
| --- | ---: | ---: | ---: |
| Build groups and ordering | 15 | 107.964 | 13.517 |
| Find 1,000 channel positions | 20 | 64.047 | 0.234 |
| Construct 1,000 late schedule windows | 25 | 0.720 | 0.417 |

## Checks performed

- 24 targeted JVM tests passed including direct and fallback mock Xtream responses, expired and rejected sign-ins, XMLTV matching, gaps, oversized lines, malformed responses, focus cancellation, holds without repeats and 10,000 synthetic short presses. Separate file imports covered 20,000 M3U channels and 120,000 XMLTV listings.
- 10 settings tests passed. Additional checks covered 16 directory configurations, 216 merge combinations, migration, validation and serialization. Host testing used selected production Kotlin files, a test profile stub and a test-only OkHttp platform shim. No authenticated cloud restore was performed.
- Full Android release variant built with preview flags, debug signing and lint exclusions. Signature and manifest verified. Installed on a software Android 10 x86_64 emulator at 960 × 540. Android System UI showed a not-responding dialog during onboarding. Waiting allowed testing to continue. This dialog identified System UI, not Eclipse.
- A private loopback provider served 240 test channels, a delayed XMLTV response and a synthetic MPEG-TS stream. A video preview was visible before listings arrived. Program titles and logos then populated. Confirmed permanent branding with transparent navigation, no-repeat OK holds for channel, category and future program panels, Watch live and full-screen now/next overlay. Observed an on-device database file after sync. This does not establish successful offline restart.

## Outstanding before stable release

The emulator workspace went offline during rapid switching. Repeat channel switching, network loss, offline relaunch, settings navigation, disabling the feature, full authenticated profile switching, real provider compatibility and regression checks. Measure cached lineup and guide presentation against 500 ms, category changes against 100 ms, input against 50 ms, video against 1–2 seconds and sustained navigation against 60 FPS on real Android TV, Google TV and Fire TV at 1080p and 4K. Record network connection and transfer separately from decoder and display time. Run eight hours of continuous playback with memory sampling, frame checks and crash/ANR monitoring. No physical-device or soak target is claimed.
