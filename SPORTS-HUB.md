# Eclipse Sports Hub Preview 31 · Live TV session replay

This Android TV test build adds the Sports tab to [Eclipse TV 1.3.1 Beta 5](https://github.com/jaymjacinto/eclipse-tv/tree/ee68cfcb09f6cdc9d31c2d430b0d21747edf6910). It uses the Android TV Sports Hub from [Nuvio + IPTV by homelessbrian, ghbarker and contributors](https://github.com/homelessbrian/NuvioPlusIPTV/tree/7957175018b3de6ff0aca9a11f5ec609607ac1c2). See LICENSE for the GNU General Public License, version 3. Existing copyright notices apply.

## Preview 31

**Eclipse Sports Hub 31 Test** (1.3.1-sportshub.31, build 1203) installs beside Preview 30 as a separate app, `tv.eclipse.preview.sportshub.test31`. Preview 30's signing key is not available for updates, so this line starts with its own preview key. Keep Preview 30 and its data. The new app has its own local settings and history. Sign in with the same account to restore playlists, then compare **Settings → Live TV → Eclipse Sync** on both before retiring the older app. Sign later previews with the same preview key, never the official release key.

- **Clock jumps.** Some channels restart or move their internal clock at ad breaks or after a provider restarts the feed. Session replay now keeps one continuous timeline across a jump of more than five seconds, for the player and the seek index. Audio and video move together. A channel without jumps is stored unchanged. This applies to channels that use the session file.
- **Long pauses with little storage.** When the session file is full and the paused position is next to be replaced, Eclipse stops reading the channel and keeps that position. On resume it continues from there. If the wait lasted 30 seconds or more, **Go live** retunes the channel. The provider can close a connection that waits. Eclipse then plays what is saved and reconnects at the live position.
- **Coming back from the TV's home screen.** Nothing reads the channel while Eclipse is hidden, so its connection holds old pictures. After 30 seconds or more away, returning to live opens a new connection. Before build 1199 it could carry on from the old one.
- `Preview31Test` and two new cases in `BufferedControllerTest` cover restarts, forward and backward jumps, timestamp wrap, audio sync, a full file with a paused viewer and a channel change while waiting. These run on a desktop. TV testing is open.

### Scrolling

- `app/src/main/baselineProfiles/eclipse-ui.txt` adds every Eclipse screen to the ART profile. The recorded profile had no rules for Sports or Live TV, so those pages started uncompiled while Home did not.
- Following rows and columns rest at their leading edge, and the Schedule rests at Home's 42% line, both on Home's spring. This replaces Preview 24's rule that a visible card never moves the list. A held key could carry the highlight past the edge on the softer spring.
- `Modifier.dpadHoldScroll` gives other lists and grids Home's held Up and Down: focus waits, the list glides on the frame clock, and the highlight lands ahead of the resting line so the list does not reverse. It is not used on lists where Up and Down reorder items.
- Settings, About has **Finish speed setup**. Android compiles a sideloaded app only when the device is idle, so this reinstalls the running APK with its own profile and Android compiles it during the install. Data is kept. It uses the updater's existing session installer, needs Android 9 and permission to install apps, and has not been run on a TV.
- The guide uses one spring whose destination moves. Paging, wraparound and number entry still jump.
- Live TV guide: `GuideGlide` measured the remaining distance with the wrong sign for a partly scrolled row, so in builds 1195 and 1196 the listings passed their row and kept bouncing. Fixed in 1197, with a test on a real list.
- `SportsCardFace` paints a game card's text, badges and colour bands in one layout. Logos stay separate, and long names still scroll. `SportsCardFaceTest` compares it with the old card pixel by pixel. Right-to-left, playing and non-team cards keep the old pieces. On the desktop JVM, a new row of cards took about 30% less time. That is not a TV measurement.
- The standings table changes one frame after the large card, and rows still showing are kept.
- `HoldScroll31Test`, `Scrolling31Test` and `Capture` drive this with simulated remote keys. They check movement and landing, not frame rate. Only a TV can confirm 60 fps.

### Opening

- `FirstLightOpening` plays once for each fresh launch, for 2.5 seconds, over whatever is loading. It always runs at its own pace to the end, even when the app is ready first. Only a new press of OK or an arrow skips it, and that press does not reach the screen behind. Titles opened directly do not get it. **Animated eclipse** and the startup splash settings still turn it off.
- `FirstLight31Test` checks its clock, keys and pictures. `Launch31Test` starts the real app signed out and watches the opening hand over to the first screen. Run `Launch31Test` separately from the drawing tests, because it leaves the app's background work running.
- **Live TV that stops to buffer (1201).** On direct MPEG-TS channels, session replay read the provider through one connection and never opened another. When a provider closed or reset it, the picture ran dry and stayed on the spinner until the 20 second stall timer tuned again. The feed now reconnects underneath the player, finds the pictures it already has and continues after them, with the clock and packet counters kept in order. A connection that goes silent is replaced after five seconds once the player needs it. If a channel can't be brought back within 25 seconds, the normal retry and the other feeds take over. Catch-up channels and Multiview tiles use the same feed without session replay.
- Replay no longer waits for storage. The newest video is played from memory and a second thread saves it. If storage can't keep up, Eclipse drops replay history instead of holding up the channel.
- HLS channels stay at least three segments from live (14 seconds or more, less when the provider's window is shorter) and no longer speed up to get closer. A direct channel that runs dry starts with a little more video next time, up to five seconds. Guide downloads wait while a channel is buffering. Live TV and movies keep Wi-Fi at full speed while something plays.
- `LiveStall32Test` runs the real player against a simulated provider that closes, resets, goes silent, restarts its clock or sends late segments. `LiveFeed32Test` covers the feed alone. Over four simulated minutes with a reset every 45 seconds, buffering fell from 62.9 seconds to none. This is a desktop simulation. TV testing is open.
- The parallel downloader could lose track of a chunk that finished while its session ended, and could report the end of the movie when a chunk was taken away before it was read. The chunk is now freed, and the player gets an error it retries.
- The movie player's controls no longer sit on a glass panel. The icons, title and progress line stay, and the selected icon keeps its accent circle.
- **Subtitles and the controls (1202).** Text subtitles already moved above the open controls. Subtitles stored as pictures, as on Blu-ray, stayed under the title and progress line. `SubtitleCueLifter` now moves them, by as much as they need. In the MPV player, pictures and ASS dialogue move too. ASS subtitles drawn by libass in the default player stay where their author placed them, because the signs would move with the dialogue.
- The official app is optimized the same way as the previews since 1202. See RELEASE-1.3.1.md.
- Graphite is also the default app icon, TV banner and Android launch screen icon since 1200. An icon someone picked in Settings, Appearance, Theme, Themes stays. Mint is still there as Original.
- New profiles start in graphite since 1200. Existing profiles keep their colors. A new profile that takes a deleted one's place no longer inherits its colors, layouts or cloud copy.
- "Choose your Eclipse experience" and the layout choice after it use the profile page's gradient in graphite. The planet picture is still available in Appearance.
- Graphite is the sixth profile accent. Older Eclipse versions report an unsupported backup when style sync sends them a profile that uses it, until they are updated.

### Fixes found on the way

- `ParallelRangeDataSource`, the movie player's parallel downloader, emptied its shared memory pools and then dropped them when the player closed. A download ending at that moment put its block of native memory into a dropped pool, where nothing could free it. The pools are now kept, a block that comes back after the player has closed goes straight back to the TV, and a source reopened for a seek is counted again. `ParallelRangeChunkLeaseTest` had been failing now and then because of this.
- A Home page without add-ons had nothing to highlight, so Up did nothing and only Back reached the menu. The message now takes the highlight.
- The Eclipse logo's glow is no longer cut off in a straight line above the ring, also while the loading screen fades in.

### Optimized build

- Preview release builds now go through R8 (`app/proguard-eclipse.pro`). Official releases still ship unoptimized code, as RC3 decided for external plugins. Names are never changed. Saved-data classes and every library a plugin can reach are kept whole. Only screens and the libraries that draw them are optimized and trimmed. That took the app code from about 119 MB to 56 MB. Test a plugin on a TV before giving official releases the same rules.
- Byte Buddy, a desktop test library that jackson-databind 2.17.0 pulled in by mistake, is no longer in the app.
- Previews contain ARM native code only, which takes about 55 MB off the download. Add `-PeclipseAllAbis=true` for an emulator.
- About 3,000 lines that nothing called and 48 pictures that nothing showed are gone, including a browse sheet that could no longer be opened.

## Preview 30

**Eclipse Sports Hub 30 Test** (1.3.1-sportshub.30, build 1194) updates [Preview 29](https://github.com/jaymjacinto/eclipse-tv/commit/8fbfef51ea96b810a6bbcecd2cad42a16b561e57) in place. Choose **Update** to keep your channels, sign-in and settings. If Android only offers **Install** or rejects the update, cancel and keep the working app. This debug-signed preview uses `tv.eclipse.preview.sportshub.test23`. Some tracking integrations are unavailable.

### Remote controls

- In full screen, press **OK** and highlight **−10s** or **+10s**. Tap OK to skip once, or hold OK to scan. The dedicated rewind and fast-forward keys work too. Xtream archives with minute precision keep their one-minute steps.
- After 400 ms the target starts moving. The longer you hold, the faster it moves. Release to jump once, or press **Back** to cancel. You can see the available time, direction and destination while you scan. A paused stream stays paused after an ordinary seek.
- **Options → Jump to session start** goes directly to the beginning of the retained session. If only part of the stream is available, look for **Jump to start of replay**. **Go live** resumes playback near the live edge. Multiview stays on the controls row.

### How far back can I go?

**Since tune-in** means Eclipse has saved the start of this stream. On direct, open-ended MPEG-TS feeds without provider catch-up, the single player keeps a temporary file for the current channel. Recording starts when the player identifies the transport stream, including the opening bytes. The same connection continues while paused or rewound, and Eclipse opens another when it drops. Short jumps use the samples in memory when possible. The session file is private and is released on a channel change, reconnect or player release. Multiview tiles do not create files.

The file grows on demand. Eclipse reserves 512 MiB, uses at most 75% of the remaining free space up to 8 GiB, and checks free space as it grows. At the limit, recent video replaces the oldest video. With less than 576 MiB free at tune-in or no writable cache, the player keeps its short in-memory replay. Higher bitrates consume space faster. Storage and decoder constraints can reduce the available time.

HLS, DASH and provider archives use their own replay windows. If an Xtream source defaults to a short HLS window and the provider also offers direct transport streams, try **Settings → Live TV → Playback → Xtream format → MPEG-TS**. Changing this setting refreshes the playlist. Retune the channel to start a new session. The app cannot recover earlier unsaved video.

### Performance and checks

- Holding a key updates the destination without repeated player seeks. The track and thumb draw in one pass. Playback history is indexed on the stream reader thread. The player reuses recent bytes and evicts old samples in batches.
- Live TV reuses channel models, avoids converting every number to text during search and stops collecting logos after three unique alternatives. Sync reuses the same validation pattern and field list. Account recovery, authentication and the server remain unchanged.
- A desktop JVM comparison of the two builds used a 10,000-channel fixture. The median allocations per search over nine batches fell from 919,128 to 281,160 bytes for a text query and from 919,128 to 439,192 bytes for a number. The fixture contained no guide entries. These results do not measure TV frame rate.
- The tests in `preview-checks` cover repeat events, release, cancellation, pause, Multiview, storage limits, rolling file contents and audio/video timestamps. Run `bash preview-checks/make-replay-fixture.sh` and pass the resulting path as `-Declipse.ts=/absolute/path/to/replay-fixture.ts`. To exercise the longer controller test, generate a 30-minute signal and add `-Declipse.longTs=/absolute/path/to/long.ts` to the test JVM.

```sh
ffmpeg -stream_loop 19 -i build/replay-fixture.ts -t 1800 -c copy -f mpegts build/long.ts
```

## Preview 29

**Eclipse Sports Hub 29 Test** (1.3.1-sportshub.29, build 1193) updates [Preview 28](https://github.com/jaymjacinto/eclipse-tv/commit/52466c40487f397ec144aa9d681aaaffca8f8642) in place. Choose **Update** and keep app data. If Android offers only **Install** or reports a signing conflict, cancel and keep the working installation. This debug-signed preview uses `tv.eclipse.preview.sportshub.test23`. Some tracker integrations are unavailable.

### Live TV replay

- On a direct live MPEG-TS feed without provider catch-up, stay on the channel for at least ten seconds, then press **OK → −10s**. Press **+10s** to move forward. Both work while paused. **Go live** returns to the leading edge with a little playback headroom.
- Eclipse retains a short tail of the encoded audio and video in the player's existing memory. The normal target is 24 seconds, aligned to keyframes. Once the player's allocator reaches 32 MiB it drops the extra history to prioritize continued playback. A channel change, reconnect or player release clears the history. There is no recording on disk.
- Seekable feeds and provider archives keep their existing controls, including minute steps on Xtream archives. Streams outside these supported formats can still report no replay window. The single-player guide preview hands playback to full screen. Multiview stays available and its tiles skip the extra buffer.

### Performance

- Home, Collections and other shared card lists start text animations and preview timers on focus. Refreshing artwork wakes only the attached cards using that URL. Conditional background artwork checks share two workers. The normal artwork loader and card sizes stay the same.
- The remote scrolling loop checks for a lost key release once per frame. Following card highlights update separately from match details. Sports guide matching reuses normalized show names. Live TV avoids starting guide probes without eligible streams.
- Search, Discover, Library and video timeline displays suspend UI subscriptions while the screen is stopped. Playback and watch-party logic keep their existing lifecycles.
- Eclipse Sync reuses verified snapshots, checks matching Live TV preferences without serializing a three-way merge, and prepares Sports restores and playlist requests off the UI thread. Profile checks, guarded writes, recovery prompts, source encryption and post-write verification stay in place. No service deployment or account migration is needed.

### Checking the preview

The offline fixtures in `preview-checks` cover remote presses and holds, Sports layout, the player controls, Multiview, sync and recovery. Generate the local test broadcast with `bash preview-checks/make-replay-fixture.sh` and pass the printed path to the test JVM as `-Declipse.ts=/absolute/path/to/replay-fixture.ts`. The transport test checks the timestamps read from both tracks. The controller test uses a loopback HTTP server to exercise paused rewind and forward with one stream request. Neither test requires a provider account.

For performance comparisons use the same TV, display mode, channel list and Sports rows on both builds. Allow artwork to warm up, repeat the same path and compare frame deadlines and 95th-percentile rendering times. Desktop CPU measurements and the virtual Android frame clock cannot establish TV frame rates.

### Preview 28 comparison

The desktop checks used the same 1920 × 1080 Robolectric fixture and Android 34 resources. After a warm-up, three passes of ten right and ten left presses on Following returned to the original game. The trace counted 153 executions of `cardTime` in Preview 28 and 33 in Preview 29. All 60 presses moved focus. Two isolated runs in opposite build order measured median test-thread CPU time per move of 8.44 → 7.28 ms and 13.72 → 11.54 ms. Mean times were mixed. These include input and layout in a simulated environment and exclude TV rendering.

On the desktop JVM, a merge of three equal, separately created settings objects with 500 favorites allocated 318,728 → 104,256 bytes per call. Building the Sports layout with 200 IDs allocated 269,384 → 50,184 bytes. Each figure is the median of nine batches after warming up the JVM. The same tests ran against both builds.

## Preview 28

**Eclipse Sports Hub 28 Test** (1.3.1-sportshub.28, build 1192) updates [Preview 27](https://github.com/jaymjacinto/eclipse-tv/commit/7e84bbb41c6d2764ad202c8b8320c6aa3cc8d6af) in place. Choose **Update** to preserve your channels and settings. If Android offers only **Install** or reports a conflict, cancel and keep your current app. The package stays `tv.eclipse.preview.sportshub.test23`.

### Live TV

- Press **OK** in full screen to find rewind and fast-forward beside **Multiview**. The remote's media buttons and the player Options menu use the same controls. The guide still handles its own media keys.
- Each press skips 10 seconds on a seekable feed. Forward stops at the live position. On a feed without a seek window, rewind can open the provider's replay if the channel advertises one. Xtream replay URLs use minute timestamps, so the controls show one-minute jumps when needed. Use **Go live** to return.
- A channel without either capability shows a message. Eclipse does not record a local DVR buffer. Replaying a past show from the guide keeps its original timeline.

### Sports

The charcoal background extends behind the top navigation and follows the profile accent. The main navigation and the Schedule / Following toolbar use the saved **Settings → Appearance → Navigation Bar** style and opacity. Team colors, score indicators and focus highlights remain distinct. Adaptive uses the known Sports header color for the toolbar to avoid a second screen capture.

### Preview checks

The TV fixture exercises Transparent, Glass, Solid and Adaptive on both bars, including zero opacity. It changes accents between Schedule and Following, then exercises held directions, reversal and selection. A second fixture uses a local two-minute Media3 timeline to check dedicated media keys, on-screen seeking while paused and opening Multiview on the same channel. Provider availability and TV performance still depend on the actual feed and device.

## Preview 27

**Eclipse Sports Hub 27 Test** (1.3.1-sportshub.27, build 1191) updates [Preview 26](https://github.com/jaymjacinto/eclipse-tv/commit/645d273800a3de3b169361a6d25010ef40343227) in place. The Android application ID stays `tv.eclipse.preview.sportshub.test23`. Choose **Update** so Android retains your local data. If the installer offers only **Install** or reports a conflict, cancel and keep the working app. Preview 25 and official releases remain separate.

### Movement and focus

* Tap to move one game. Games already in view stay in place. Holding Up or Down in Schedule or Following starts a continuous scroll using the same frame clock and long-frame limit as Modern Home. The speed scales with the height of a Sports row.
* The focus outline hides during a vertical hold. Releasing the key selects a visible game in the direction of travel. Schedule remembers the column where available. Following remembers each row’s game. If the remote loses the release, the drag times out after 160 ms without another repeat.
* Left and Right stay on individual games. Repeats are spaced by at least 80 ms, or 48 ms with fast horizontal navigation enabled. Fresh taps and reversals respond immediately.
* Card sizes, live score updates, playback and playlist sync are unchanged. This preview uses the same debug signing certificate as Preview 26. Some third-party tracking integrations remain unavailable.

### Simulated hold comparison

The same 1920 × 1080 Following fixture ran against the Preview 26 controller and the Preview 27 changes. It starts on the first of 14 rows. After the initial Down press, it waits 300 ms, sends 16 repeats spaced 75 ms apart and releases. The position samples below cover the first 30 intervals of 25 ms after repeats begin, before either version reaches the end.

| Measurement | Preview 26 | Preview 27 |
| --- | ---: | ---: |
| Movement per interval | 52–102 px | 93–94 px |
| Games gaining focus during the hold, including the first step | 13 | 2 |
| Game opened after release | Row 14, game 1 | Row 14, game 1 |

This comparison measures list positions and focus on a simulated clock. It cannot measure dropped frames or rendering time on physical hardware. The `Capture` regression test also covers a missing key release, a reversal, OK during movement and the return to a saved game.

### Test on a TV

1. From the right column of Schedule, hold Down across several screens. Release, then press OK. Check that the selected game opens. Repeat with the video window open in the single-column layout.
2. In Following, move right several games and hold Down. Release, then go back to the first row. Check the remembered game, the standings preview and immediate direction changes.
3. Compare the same routes in **Quick settings → Frame check** with the same video settings and warmed artwork. Use the display’s refresh deadline. The simulated remote tests verify movement and selection. Frame rates require measurements on a TV.

## Preview 26

**Eclipse Sports Hub 26 Test** is a recovery update for the installation with working channels in Preview 23. It carries the changes from [Preview 25](https://github.com/jaymjacinto/eclipse-tv/commit/3db1c31d21f9a39f45cf5cbfc79e8247cb4373c3). Version 1.3.1-sportshub.26 (1190) targets `tv.eclipse.preview.sportshub.test23`. It leaves Preview 24/25 and the official app installed separately. This test build uses the preview debug certificate and lacks some third-party tracking IDs.

### Update the working TV

1. Keep both installations and their data. If you have Preview 23, open the APK and choose **Update**. If Android offers only **Install** or reports a signature conflict, cancel. Never uninstall the working copy to force an update.
2. In Preview 26 check that your channels play. Open **Settings → Live TV → Eclipse Sync** and choose **Check now**. Read the **Playlists, guides & sign-ins** line. The other three checks cover separate profile settings.
3. If it says **Ready for sign-in** with the expected counts, open Preview 25 on the same account and choose **Check now**. Verify playback there. No repair is needed.
4. If **Repair from this TV** appears on the installation with the complete list, review the count first. **Use this TV’s list** replaces the account’s active playlists, guides and sign-ins for every profile. A separate safety copy of an existing record must verify first. This preserves the original encrypted record even if it cannot be opened. Cancel if the TV’s list is incomplete. A previously synced account whose backup is now missing can create a new backup after confirmation.
5. If **Keep both lists** appears, the first sync would remove local playlists. **Combine lists** keeps the two sets, including any playlists previously removed elsewhere. Cancel leaves them unchanged.
6. If a service, sign-in, safety copy or storage check fails, keep the working installation. Share only the exact status text. Never send URLs, sign-ins or keys.

### Pairing error with no Repair button

Check **Settings → Live TV → Sources → Playlists** in Preview 26. An empty installation cannot replace the account list. The verified times for profile preferences are independent of playlist recovery. An old pairing error can occur before any request to the recovery service.

If you cleared the app’s data or uninstalled it, first look for a working copy on another installation. If none remains, use **Add a source** in Preview 26 to save the complete list again, including any separate guides. Confirm playback, then choose **Eclipse Sync → Check now**. If repair appears, follow step 4 above. If the status already says **Ready for sign-in**, skip repair. Leave Preview 25 empty until you can use it to confirm automatic restoration on the same account.

### What the earlier messages meant

In the distributed Preview 23 APK, the recovery service address was blank. Preview 24 and 25 had the address but ran in the separate `test24` sandbox. Neither could use Preview 23’s private copy to establish or repair the account backup. A missing service address alone would show “Account recovery unavailable” on a first upload with no record. The old “Sync pending” and “Couldn’t open this backup” messages covered multiple failures.

A regression check ran the original sync controllers using simulated storage, account transport and synthetic data. The sender had local sources and no recovery service. The receiver had no local sources and a working service.

| Account record | Preview 23 | Preview 25 |
| --- | --- | --- |
| No record | Account recovery unavailable | No playlists or guides |
| Empty JSON object | Sync pending | Couldn’t open this backup |
| Incomplete encrypted payload | Sync pending | Couldn’t open this backup |
| Invalid legacy pairing data | Sync pending | Couldn’t open this backup |
| Valid sign-in record with invalid obsolete pairing data | Account recovery unavailable | Couldn’t open this backup |

This establishes which cases can produce the symptoms. The account record itself remains private. Preview 26 reports the individual failure and can open a valid sign-in backup independently of obsolete pairing data. The original holder can upgrade malformed legacy pairing data only after authenticating the encrypted playlist and verifying account key recovery.

### Safeguards and checks

* A repair requires a local playlist, the authenticated owner, a matching local snapshot, an unchanged account revision and explicit confirmation. The app refuses to overwrite unrecognized formats. It never silently resets a key after an account or network error.
* The safety copy uses a separate account slot, `eclipse_tv_hold_1`, profile 1. It must be empty or contain the exact same document. A readback mismatch blocks replacement. Normal playback and automatic checks never read or write the safety slot. There is no automatic rollback of an unreadable document.
* After first publishing a recovery key or repairing the backup, the app pulls the guarded record again and uses a fresh sign-in recovery path without the local key. The returned list must match before the TV records success.
* `SourceRecoveryTest`, `SourceArchiveTest` and `SourceSyncFlowTest` cover status mapping, pairing compatibility, guarded writes, stale confirmations, archive failures, failed recovery and a second installation. The [client and Worker interoperability check](qa/eclipse-sync/roundtrip/README.md) uses a synthetic identity. Physical TV storage and live authenticated service behavior require verification on the device.
* Build with `bash scripts/build-sports-preview.sh`. The default slot for this branch is 23. Compare the APK signing certificate, package and version against the actual Preview 23 before distributing the test update.

## Preview 25

Based on [Preview 24](https://github.com/jaymjacinto/eclipse-tv/commit/c81b0ea1c9d442be1ed4f3fdde7c9cfcfb4e869d). **Eclipse Sports Hub 25 Test**, version 1.3.1-sportshub.25 (1189), uses the same Android application ID as Preview 24, `tv.eclipse.preview.sportshub.test24`. The default APK updates the matching Preview 24 installation in place. Previews 17 through 23 and the official Eclipse TV app stay separate. This debug-signed APK lacks some third-party tracking IDs.

### Keeping working channels

Choose **Update** if Preview 24 is installed. If Android rejects the update, keep the working app, its data and any backups. Each preview has private storage. A playlist saved only on a different installation must be uploaded from that installation or added again on the TV. Never send credentials, recovery material or playlist URLs to support.

Open **Settings → Live TV → Eclipse Sync → Open Eclipse Sync** and select **Check now**. If recovery is pending or there is no playlist, the panel lists other installed Sports preview numbers it can find. This check stays on the TV and only reads package availability. It cannot identify which installation has working channels.

| Status | Next step |
| --- | --- |
| Ready for sign-in | Check the playlist count. If Live TV is hidden, select Turn on Live TV. If the guide is empty, select Refresh channels. |
| No playlists or guides in this account’s backup | Check the working app on the same account. A guest or local-only copy is unavailable to a different installation. |
| Older backup | Open the installation with the original sources while signed in, then return and check again. |
| Sign-in or account owner | Use the account that owns the backup. Linking a different account does not grant it access to playlist logins. |
| Read, recovery, upload or storage failure | Keep the working installation. Retry after the connection or storage recovers. The exact status text can be shared without sending account details. |

### Changes and checks

* Check now queues another pass while a check is running. It rechecks the recovery key even if the current session has already validated the backup. A failed check invalidates that cached verification.
* A timed-out request no longer ends the foreground retry loop. Switching profiles and leaving the app still cancel outstanding checks. The app completes an in-flight protected settings write before releasing the local write lock.
* The recovery service can try a newly issued session once after an authentication failure. The app confirms token expiry with the official provider before it requests a refresh. All account and profile checks still apply.
* A successful check with an empty account has its own timestamp. Specific messages replace the generic pending status for account, network, upload, backup and local storage errors. The panel never prints raw exceptions, service responses or playlist addresses.
* `SourceRetryTest` covers timeouts, cancellation, session renewal and access restrictions. `SourceSyncFlowTest` uses real LiveStore and source merge logic with fake cloud transport and device storage. It tests interrupted reads, guarded upload failures, an in-place update, a second installation, an open editor, manual checks, denial and recovery. Physical Android Keystore behavior, provider access and live account recovery need an on-TV check.

To prepare a recovery update for a **confirmed** older Preview 20–23 installation, the maintainer can run `bash scripts/build-sports-preview.sh -PeclipsePreviewSlot=21` with the matching version number. Verify that the package ID and signing certificate match that exact installed preview and that the version code is newer. The Preview 25 branch defaults to the Preview 24 slot. No build can import another app’s private files.

## Preview 24

Based on [Preview 23](https://github.com/jaymjacinto/eclipse-tv/commit/492b36d5736ef54e4c3417af34a58a30296e9d5b). **Eclipse Sports Hub 24 Test** uses package `tv.eclipse.preview.sportshub.test24` and version 1.3.1-sportshub.24 (1188). The test APK uses a debug key and installs beside older previews and Eclipse TV. Device settings and watch counts stay with each installation. The tracker integrations that require separate client IDs are unavailable in this test APK.

### Sports

* A move to a visible game keeps the row in place. Schedule and Following scroll only far enough to show the focused card, with room for the Following heading above it. The large empty space after each row has been removed.
* Following cards now measure 226 × 94 dp. Schedule cards are 82 dp high. Both keep the focus outline and tint at a fixed size. The hero and game details retain their larger layout.
* Long team names start scrolling after the list settles. The standings preview waits briefly for a pause in remote input. Live scores and manual refresh keep their existing timing.
* Nearby logo sizes reuse the same image requests. The decoded size rounds up by at most seven pixels. Wrestling show marks use the same cache and fallback as other badges.

### Live TV sign-in

The distributed Preview 22 and 23 test APKs had an empty `ECLIPSE_WORKER` value. This disables the account recovery service for encrypted playlists. The preview script now supplies and verifies the public service address. The existing account checks and encryption remain in place. A build without the service now identifies the missing configuration when recovery is blocked.

Keep the installation with working channels until the new copy is verified. Sign in with the same account and check **Settings → Live TV → Eclipse Sync**. If the app reports an older backup, reopen the signed-in installation that has the working sources once, then return to Preview 24. Sources saved only on another installation need to be synced from that installation or entered on the TV. Guest data stays local. Removing a synced source changes the account copy. See [sign-in recovery](worker/Setup-Sync.md) for details.

### On-TV comparison

Use the same account, leagues and video preview setting for both builds. In Following, press Right twice from the first game, then hold Right past the screen edge, reverse, move down several rows and return. Repeat in Schedule with and without video playing. Compare missed frames during sustained movement on the same TV. A 60 Hz UI can display at most 60 distinct frames per second.

## Preview 23

Based on [Preview 22](https://github.com/jaymjacinto/eclipse-tv/commit/a4d649d490a949df4315af1608ca068484f5f0f7). The test app is named **Eclipse Sports Hub 23 Test**, package `tv.eclipse.preview.sportshub.test23`, version 1.3.1-sportshub.23 (1187). It installs alongside Preview 22 with its own local settings and watch counts. This offline APK uses a debug key and lacks private configuration for some metadata and tracker integrations.

### What changed

* Following and the league picker move focus to the adjacent card when it is outside the viewport. The row can animate to the new focus without first jumping a full card. Holding a direction still stops at the edge.
* On Following, the large preview reads the selected game in its own composition scope. Cached cards only initialize their scale animation when they need it. The focus outline, score flashes, video, and existing animation preferences remain available.
* The app reuses logo requests by URL and pixel size for the lifetime of the Sports screen. TVs with smaller app heaps keep fewer request descriptions and fewer nearby rows. Coil still manages the image memory budget.
* Large lists of followed teams use an index for schedule, standings and alert lookups. Teams that play in more than one competition keep their existing follow rules.
* Home cancels obsolete requests for off-screen artwork and waits for remote input to settle before warming another image. Optional week-ahead updates can wait up to 1.5 seconds. Live scores and manual updates keep their existing timing.

### Check on a TV

1. Open **Sports → Following**. Move right several games, pause, then hold Left. Reverse direction while the row moves. Check that focus stays on the intended game and OK opens it.
2. Move down several rows and return. Check that the same game is selected. Try the same route with and without live preview playing.
3. In **Quick settings → Frame check**, repeat a 30-second route on each build. Compare D-pad gaps, Android deadlines where available, and render times separately. Use the same games and let logos load before comparing. A 60 Hz UI has about 16.7 ms per refresh.

The automated remote test checks focus and intermediate row positions using a simulated TV. Its clock cannot predict device FPS.

## Preview 22

Based on [Preview 21](https://github.com/jaymjacinto/eclipse-tv/commit/c7e88ee13aa569c7ba19b41979c73deccf9471c8). This separate Android TV test app uses `tv.eclipse.preview.sportshub.test22`, version 1.3.1-sportshub.22 (1186). Keep your current installation and its data. The new app starts with its own local preferences and viewing counts. The offline APK is debug-signed and lacks private configuration for some metadata and tracker integrations.

### Scrolling

* Standings builds a next-game index off the UI thread when the schedule or league family changes. Moving the highlight looks up one team. Unrelated table updates no longer redraw the selected league panel.
* Sports reuses resized logo URLs and draws team shadows and progress bars with fewer layout elements. Score checks skip temporary lists. Following stops adjusting when less than one pixel remains.
* D-pad presses let background guide matching yield during navigation. Short Live TV scrolls can change direction mid-animation. Large jumps still move directly to the destination.
* The ambient timer checks the latest interaction when it wakes. Holding a direction no longer restarts the timer on every key repeat.

The Preview 21 appearance defaults, navigation transparency, Most Watched and Favorites controls remain available.

### Check scrolling on a TV

Open **Quick settings → Frame check**. For 30 seconds, scroll several rows down and up in Schedule, then hold Right and Left in Following. Take a photo of the final two lines. Repeat on the same device and schedule after the logos have loaded. The readout disappears automatically. Frame check is off by default and available only in Sports Hub previews.

* **D-pad** reports gaps between Android UI frame timestamps during directional input on Android 8 and later. A new burst starts after 300 ms without a press. Idle gaps between bursts and missing reports do not count. At 60 Hz a refresh takes about 16.7 ms. Some UI updates only draw on demand, so these gaps alone cannot establish how many frames the panel displayed.
* **Render** uses Android's total frame duration over the test, excluding first draws and invalid readings. The 12.5 ms target appears only at 80 Hz or above. On Android 12 and later, the deadline percentage compares total duration with Android's per-frame budget. Lost samples refer to missing reports.
* **p95** is the 95th percentile for each line. Compare the same metric across runs. Preview 21 measured total duration only, and truncated percentages below 1% to zero.

## Preview 21

Based on [Preview 20](https://github.com/jaymjacinto/eclipse-tv/commit/40901eaeeb7c5ca9a68077bd42c4fa502bf69903). This separate test app uses `tv.eclipse.preview.sportshub.test21`, version 1.3.1-sportshub.21.1 (1185). It can coexist with Preview 20 and the official app. The offline APK uses debug signing and omits private service configuration needed for some metadata and tracker integrations.

### Most Watched

Open **Live TV → Show shortcuts → Most Watched**. Each visit counts after 10 continuous seconds of live playback, including a playing preview. Moving the highlight, failed streams and archive playback add nothing. Pausing and resuming the same qualifying tune does not add another visit. Counts start fresh on this installation and stay on this device for each account and profile. Recent keeps its existing chronological order.

* To rank all channels, open **Settings → Live TV → Groups → Channel order → Most Watched**. Favorites, provider groups and custom groups follow this order. Ties keep the underlying order and unwatched channels stay at the end. The shortcut itself contains only watched channels.
* To rank just Favorites, leave Channel order on its usual setting and enable **Favorites by Most Watched** in Groups. You can also hold OK on a favorite in Favorites and choose **Sort Favorites by Most Watched**. Use **Restore Favorites order** to undo it.
* Choosing Most Watched preserves manual moves. Select Custom to return to them. You can hide the shortcut in Groups or clear its counts separately from Recent under Manage changes.

### Appearance and scrolling

Home defaults to Banners, with Standard banner and poster sizes. Collections starts with Automatic format, both sizes Medium and the first preview row selected. Navigation stays Transparent by default. Saved settings and existing per-row preferences take priority.

Schedule prepares nearby rows and Following keeps a small buffer of adjacent cards. Following also remembers the last game selected in each row, even after scrolling it offscreen. Focus moves immediately while scrolling text waits for the selection to settle. Live scores start flash timers only on a change. Browsing requests a high frame rate on Android 15 and later and releases the hint for fullscreen playback.

For a device check, choose **Quick settings → Frame check** and scroll for 30 seconds. Compare the same route on both builds, including rapid direction reversals. Check display Hz, the percentage of UI frames completed within 16.7 ms and 12.5 ms, and the 95th percentile duration. A 12.5 ms budget corresponds to 80 fps. The percentages describe rendering time, and visible frames also depend on the display mode, TV hardware and system scheduling.

## Preview 20

Based on [Sports Hub Preview 19](https://github.com/jaymjacinto/eclipse-tv/commit/0b4dc911f5987d1419ce96e34810b6ae74f849c7). The separate test app uses `tv.eclipse.preview.sportshub.test20`, version 1.3.1-sportshub.20 (1183). You can keep Preview 19 and the official app installed. The offline preview uses a debug key and leaves private service settings out. Some metadata and tracker integrations need those settings. Changing signing keys requires uninstalling only the affected test app.

The top navigation bar defaults to **Transparent**. A saved or synced style still takes precedence. You can change it under Appearance → Navigation Bar → Navigation Bar Style.

**Live now** includes live games from Following as well as the current feed. Followed teams appear first, then followed leagues and other followed events, then the rest of the visible live games. A team you follow can appear even if its league is hidden on Schedule. A newer result or delayed start in the current feed takes precedence over a saved schedule for that game. A listing does not guarantee an available stream.

On Schedule, Back from a game finds its card even if the game has moved into a different section or the video window has changed the number of columns. If the game has left the schedule, focus goes to the first remaining game. Choosing a sport or league also goes to the first game. The active page keeps a short underline as you move across the toolbar.

For a TV check, open a game several rows down in the right column, start a video preview, then go back. Confirm the same game is highlighted in the single column. Repeat after a game changes from upcoming to live. Use a test profile for changes to synced settings.

## Sports on TV

Use the icon bar to open Schedule, Following, Standings or Networks. The active page keeps a tinted background while the remote highlight moves. More opens recent channels, spoiler protection and Sports settings. The Schedule switches to a single column when a video window is in use. Following highlights your teams and keeps the league table alongside the matchup. Standings tracks the selected team. Networks displays current and next programs where available. Press OK to preview a channel with the video window enabled, then OK again for full screen. Hold OK for sources.

For remote testing, change dates, return from a game to the same card, switch standings conferences and toggle spoiler protection. Check a network with and without guide information. Try a two-channel Multiview session, switch audio and return to single playback. Check a live game, a pre-game and an event without two teams.

## Live TV add-on playback

Preview 18 keeps a pending tune when opening full screen. Add-ons can reuse playback connections, and the resolver remembers which metadata ID worked for the lifetime of the catalog. It still requests a fresh media link on each new tune. Segmented add-ons can start at 850 ms of buffered media. The recovery buffer stays unchanged. The live target moves two seconds farther from the edge to allow for late segments. Adaptive streams can temporarily step down after a stall and release the cap after 45 seconds of uninterrupted playback.

For a TV comparison use the same channel at similar times on Preview 17 and 18, one at a time. Open full screen during startup and check for a single tune. Compare time to first picture and interruptions over ten minutes. Try a segmented channel and a raw stream. Check that a manual retry after a failure and switching away from the channel both still work.

## Public guide for Live TV add-ons

Open **Settings → Live TV → Sources → Public guide**. Automatic uses up to two supported regions with the most add-on channels. Eclipse checks channel and catalog labels first and uses the TV country for unmarked channels. A specific region restricts the lookup and supplies the default for unmarked channels. Off stops these downloads and removes the automatic layer. The choice is local to this profile on this TV.

Eclipse uses the [EPGShare01 directory](https://epgshare01.online/epgshare01/) for the United States (US2), United Kingdom (UK1), Canada (CA2) and Australia (AU1). The project does not bundle or redistribute any schedules. Use the service for lawful viewing and review availability and service terms before a public rollout. The US2 file has national networks and limited local coverage. No listing is guaranteed.

Manual assignments take precedence. Otherwise the order is native add-on schedules, configured guides, then public listings for uncovered time. The public layer applies only to add-on channels. The app downloads regional files in sequence with a 192 MiB decompressed limit each. It checks encrypted local pages first and normally reuses them for 12 hours. A failed download leaves valid saved listings available. Checking or changing this option never adds a playlist to account sync.

### Check on a TV after building

1. Use a test profile with Live TV enabled, installed TV add-ons enabled and no configured IPTV or XMLTV source. Do not delete a synced playlist to run this check.
2. Open Sources. Confirm the native and public counts are separate. If the native count is zero, the **All guides** count can still increase. Wait for **US updated** or **US saved guide**. Compare A&E, ACC Network and ESPN with actual programs. Verify ESPN2 and West feeds separately.
3. Choose **Off**. Check that the extra listings clear and tuning still works. Restore **Automatic** and check that the saved guide returns. Repeat with a manual assignment and a configured guide. Confirm those programs remain in place.
4. With the add-on catalog still accessible, test a failed guide download against a populated cache. Check for a saved-guide status. Verify no program stays on past its end time.

On Preview 16 the same US guide can be tried manually under **Settings → Live TV → Sources → XMLTV guides → Add**. Save `https://epgshare01.online/epgshare01/epg_ripper_US2.xml.gz` as a guide. This older version may require assigning channels individually. A manually added guide can sync to other installations. Preview 17 skips downloading the same URL twice.

### Verification status

The standalone matcher passed the fixture checks and the same checks with the 793 published US2 station IDs on December 26, 2026. The repeated 1,140 lookups exercise ESPN and ESPN2 and do not measure real coverage. To reproduce the fixture check with a JDK from this directory, run

```sh
mkdir -p build/region-check
javac -d build/region-check app/src/main/java/com/nuvio/tv/live/RegionalGuide.java qa/RegionalGuideCheck.java
java -cp build/region-check com.nuvio.tv.live.RegionalGuideCheck
```

The Gradle wrapper could not download Gradle 8.13 in the preparation workspace. Android compilation, the new PublicGuideTest integration tests, device performance and live schedule retrieval remain unverified. Run the build and tests below using the existing preview environment before installation.

## Checking the PenguPlay guide in Preview 16

Under **Settings → Live TV → Sources**, turn on **Use installed TV add-ons**. Select **Refresh add-ons** and wait for the update to finish. Leave other IPTV sources disconnected for an isolated test. There is no need to remove existing playlists to use the feature.

- **PenguPlay native guide** counts current programs from the installed add-on, including its saved schedules and channel metadata. **All guides** can also include matching XMLTV schedules.
- The page report counts successful catalog requests, including empty pages. It compares distinct channel IDs with usable program times to imported rows. A match can be for a later program. It excludes the separate channel detail requests and cached results.
- If the report says **No program times returned**, open a channel in the guide and pause there. Check the individual channel message in Sources. If both are empty, the responses Eclipse read contained no times it could display. An HTTP error or unmatched IDs calls for a different investigation. Share the status lines only, keeping installation URLs and credentials private.

Eclipse checks the configured PenguPlay manifest, tries daily TV catalogs even when saved guide hints are missing, and looks for inline schedules if a daily request finds nothing. It can sample channel metadata even when unlisted rows are hidden. The [Stremio EPG protocol](https://github.com/Stremio/stremio-addon-sdk/blob/master/docs/epg.md) requires real program times. Eclipse never fills blank slots with invented times. The included PenguNativeTest uses simulated HTTP responses for eight catalogs and 1,140 channels. It does not certify current coverage on any account.

## Checking a Live TV add-on in Preview 15

Preview 15 keeps completed channel lookups when focus moves or the side panel opens. Only completed requests start the two-minute cooldown. Unfinished channels remain eligible for lookup on the next visit. The player and source selection are unchanged.

Under Live TV add-ons, **Later only** means a schedule starts in the future with no program at the current time. **No current or upcoming listing** includes channels with no usable schedule, expired listings, failed requests and channels whose individual schedules have yet to load. These counts cover all installed TV add-ons. The channel-specific message reports the most recent focused lookup. It distinguishes future or expired schedules, missing or unusable times and network errors.

Under Settings → Live TV → Sources → Live TV add-ons, **On now** counts installed add-on channels with a current program. It includes matching XMLTV listings. Refresh add-ons once and wait for Updating to disappear. Check a channel near the end of a large group. If it is still blank, pause on it and check the last lookup message in Sources.

Preview 14 reads the native EPG flag and still supports catalogs that advertise only the date parameter. A short page no longer ends a download. The reader stops at an empty or repeated page, with bounds of 2,000 distinct channels per catalog and 10,000 imported add-on channels overall. Catalog and schedule requests have separate time limits. A transient schedule failure gets one retry. Successful pages remain available even if a later page fails.

Current schedules arrive before next-day schedules. Eclipse reuses valid program times and titles from an encrypted, profile-specific snapshot after the installed channel list loads. The snapshot excludes stream links and program artwork. Changing the configured add-on URL invalidates its cached listings.

1. Sign in to the same account and profile. Go to Settings → Live TV, enable Show Live TV and open Sources. Turn on Use installed TV add-ons. Refresh add-ons reloads the channel catalog and schedule.
2. In Live TV, press Left to open groups, choose the provider group, then choose a channel. A missing listing does not prevent playback. Check playback separately from the schedule.
3. For comparison, go to Discover → Type → TV and choose the provider's catalog. Check the name of the add-on beneath the catalog or on its detail page. Try the same channel. Share only the error text or HTTP status, without private URLs or account information.

Preview 13 follows temporary redirects between HTTP and HTTPS for resolved TV add-on streams and Sports stream checks. The destination controls the transport. HTTP traffic is unencrypted. TLS verification remains enabled for HTTPS. Requests to a different origin omit cookies, authorization and custom credentials. This change leaves regular IPTV network settings unchanged.

If catalog listings are missing, pause on a channel in the guide. Eclipse checks the channel and up to eleven other visible channels, two requests at a time. The last lookup status appears in Settings → Live TV → Sources → Live TV add-ons. Refresh add-ons clears the lookup cooldown. If the provider supplies no times, a matching XMLTV source can still supply the schedule.

A TV catalog declaring the date parameter can supply [native program listings](https://github.com/Stremio/stremio-addon-sdk/blob/master/docs/epg.md). The app requests today and tomorrow in UTC, merges midnight overlaps and refreshes schedules hourly while active. A manual XMLTV match takes priority. The add-on may only provide schedules for some channels. Dated catalogs are loaded separately from tuning.

Add-on playback uses the same default user agent, IPv4 preference and HTTP/1.1 transport as Discover. It keeps supported request headers, uses playlist format hints and can switch between HLS and progressive playback after a parsing error. With reconnect enabled the player can request a replacement link after exhausting alternatives. HTTP and format errors are displayed without the stream URL.

## Sports navigation

Preview 11 puts the four pages and four actions on one row. The underline marks the active page while focus moves. Choose More for Recent channels, Spoiler-free and Sports settings. Edit the league list beside the sport filters, even on days without games.

Schedule groups the league, status and game clock on the left of each matchup. Following pairs a stacked scoreboard with broadcast information. Use Left and Right to cycle featured events. Preview 10's matching, player and sync logic are unchanged.

## Glass and navigation

Preview 10 uses accent-tinted gradients and fine highlights on controls. The guide cells and posters stay clear. The dashboard pairs Appearance with Home & Collections, then Playback with Live TV. Accounts, Connections and System share the bottom row for unrestricted profiles. Quick settings still provides Frame check. In the live player, seek and live controls precede Multiview and channel tools. Use Settings → Live TV to enable Live TV and Sports on a fresh install.

## Faster startup and navigation

Home now reveals a usable layout as soon as a catalog, collection, hero or Continue Watching section is available. Other sources can finish in the background. An empty account still has an initialization grace period. Home no longer plays an extra slide and fade after startup. Modern Home requests visible catalog rows before prefetching up to two more rows.

Browsing motion controls the main navigation fade and Settings tile focus. Normal uses a 150 ms page fade and Fast uses 75 ms. Off skips the page fade. Automatic stream-to-player handoff stays immediate. The outgoing Live TV screen skips its exit fade to avoid retaining the preview during the next screen.

The guide assignment picker filters and sorts XMLTV channels in the background. Sports reuses region and playing-game results until their inputs change. Collections reuses measured row height during horizontal navigation.

### Checking performance on a TV

Use Quick settings → Frame check. For the next 30 seconds, switch between tabs, hold the remote through a long catalog, move between collection groups and scroll the guide. Repeat the same route on both builds using the same TV, profile, motion setting and sources. Compare the share within 16.7 ms and the 95th percentile frame time. Measure a fresh sign-in separately from revisiting cached content. Remote services, device decoding and the stream provider can still affect load times.

## Profile picker and Live TV guide

After QR sign-in, the default profile picker uses a dark gradient called Dusk. It replaces the old planet scene even when that choice comes back from sync. The corner wordmark remains. Other background choices and Collections are unchanged.

In the guide, press Left on the current program, an empty current slot or a past program to open Categories. Right returns to the guide. From future listings, Left steps back one listing at a time until live. On catch-up channels, use the remote’s Rewind key to browse history.

Settings now uses a dark gradient derived from each profile’s accent. Changing that accent updates the background throughout Settings.

## Choosing a sports broadcast

Open Sports → More → Sports settings or Settings → Live TV → Sports. Auto select source appears just below the section selector. Profiles with no saved playback choice start in manual mode. Existing Play immediately and Check streams first preferences keep automatic selection enabled.

- **Off** opens the game page. Choose a channel under Your channels, then press OK.
- **On** lets OK select the best eligible channel. Hold OK to choose a feed yourself. The Playback section also offers Check streams before playing, which can add a delay. Track checks can detect some unavailable feeds but cannot identify what is on screen.
- The guide for the current minute takes priority over resolution and past viewing. A specific game assignment is respected when eligible. A next-event listing, a placeholder or a replay can remain visible for manual use without winning the automatic pick. If the guide has no reliable live choice, Eclipse can rescan the game and return to the channel list.
- To check the behavior, try a game with an inactive PPV listing and a current listing naming both teams. Check the Best label, toggle automatic selection, try OK and hold OK, and verify the selection after reopening Sports. Actual availability depends on your provider, guide accuracy and stream access.

## Check automatic recovery

Leave the old installation closed for a clean test of an upgraded backup. Sign in on this preview and select the same profile. Visit Settings → Accounts → Eclipse Sync to see the last checks for account sources and profile preferences. Look for **Ready for sign-in** with the expected playlist and guide counts. No manual restore is required for an upgraded backup. The same dashboard is accessible from Live TV settings. Check now requests a fresh sync.

Show Live TV and Show Sports are initially off and remain local. Turn them on under Settings → Live TV to see the tabs. Test one channel, a favorite, followed teams and the profile layout before changing anything in the old app. Source edits are shared with other signed-in profiles on this account. Removing the final source explicitly can clear it across devices.

Changes to saved playlists and guides trigger a sync even during a phone session. Remote changes wait for an active source editor or download to finish. Empty local data by itself cannot confirm a last-source deletion. The app retries transient failures while active. Cloud checks require a working network and account session.

## Live TV add-ons

1. Under Settings → Home & Collections → Content & Discovery → Addons, install or enable a trusted add-on that offers a browsable TV channel catalog and direct HTTP(S) streams.
2. Turn on Show Live TV. Under Live TV → Sources, leave **Use installed TV add-ons** on. Check the channel count or choose **Refresh add-ons**.
3. Open the guide and choose a channel from the add-on’s group. A separate playlist is optional. For catalogs without native schedules, an XMLTV source can provide listings. If the guide hides unmatched channels, disable Hide unlisted channels to see them.

The app reads catalogs for the active profile and resolves stream links at tune time. Add-on installation is separate from playlist backup. Search-only catalogs, torrent-only or external-player-only streams and on-demand catalogs are excluded. No channels or subscriptions are bundled. Catalog loading is capped at 32 catalogs, 10 pages and 2,000 channels per catalog, with a combined limit of 10,000 channels.

## Eclipse Sync

Sign in with the same Nuvio account and choose the same profile. Open Settings → Accounts → Eclipse Sync to review Colors & backgrounds, Home cards, Collections and Navigation & motion. Automatic sync starts on for signed-in profiles without a stored choice. Explicit opt-outs and skipped categories in that installation remain in effect. Guests do not sync. Manual Save and Restore remain available when auto sync is off.

On the first merge, each existing cloud category takes priority. Missing categories are filled from this installation. If your preferred layout only exists in an older installation, check that installation’s cloud backup before starting the preview. Appearance sync pauses during the detailed comparison. Sports updates do not count as appearance changes.

Live TV and Sports have independent controls. On the official account service, an encrypted source backup with a recovery key restores automatically after sign-in for all profiles. The app checks that it can retrieve the key before publishing the first backup. If account recovery is unavailable, existing sources stay on the device and the app retries when active. Allow the first sync to finish before removing an installation. Account recovery relies on the trusted Eclipse service.

Older encrypted backups can lack an account recovery key. An installation with the original key must run online once to upgrade them. If the original key is lost and no account key was ever stored, the encrypted backup cannot be restored from sign-in alone. A new playlist needs to be entered if no backup exists.

## Sports

1. In Settings → Live TV, turn on Show Sports. Turn on Show Live TV to watch channels. Both tabs start off on a fresh install and their visibility stays local to each profile on each device. The Sports settings section follows Guide & display. Go to Sports → Schedule. Press Up from the first row to return to navigation. Select a live game to choose a channel. Turn on Auto select source to start watching with OK and hold OK for details. Live now lists live games with followed teams first. More → Spoiler-free hides scores. More → Recent channels keeps up to 12 channel identifiers hashed on the active profile and only offers channels currently available to it.
2. Choose Follow to search for a team or league, or use Follow a name for guide keywords. Following collects your choices. Automatic startup switches to Following once you have favorites. In Settings you can choose a fixed start page and change tab order.
3. To watch, enable Live TV and connect a compatible TV add-on or a playlist with guide data. The same channel can have several streams. If playback fails with reconnect enabled, Eclipse tries unused alternatives and then other eligible matches for the live game within a limited retry budget. An archive from the provider can enable From start. There is no recording or DVR.
4. Look for Game in the full-screen player for a matched live event. Stats and other panels depend on coverage. Press OK to show controls and choose Multiview in either live player. The current channel is selected when available. Pick another channel and select Watch. Or open Sports → Multiview to start with an empty selection. Use Channels even if the guide has no matched games. Press OK on a tile for sound. Full screen opens the tile with audio. Back edits the selection. When two games share a stream, Eclipse looks for a different eligible broadcast. Close returns to the original live channel when available, or to Sports if you started there. Opening the selector stops the original stream. Catch-up does not offer Multiview. The limit is two on low-memory devices and four otherwise. Each tile needs a separate stream and decoder. Provider and hardware limits can be lower.
5. Use Sports → More → Sports settings or Settings → Live TV → Sports for layout, channel selection, playback, scores, alerts and profile sync. Show Sports controls the tab. A sports-only playlist is excluded from the regular guide.
6. Highlighting a search field leaves the keyboard closed. Press OK to type.

## Integration changes

The Eclipse schedule, accent colors, scoreboard cards, follow actions, settings and Multiview use the existing profile and Live TV session. The implementation adapts upstream sports models, score sources, matching, team selection and event details. See app/src/main/java/com/nuvio/tv/livetv/sports, values/sports_port.xml and the matching tests.

- The guide adapter shares duplicate listings and refreshes the channel index off the main thread. Player retries stay within one budget. Multiview stops the preview, uses smaller buffers and releases its players on exit.
- Signed-in profiles automatically sync portable Live TV preferences (eclipse_live_prefs_1) and Sports preferences (eclipse_sports_2 with migration from eclipse_sports_1). Use the same profile on each TV. Source sync is separate. Sports sync includes follows, display options, tab order, shortcuts and hashed sports-only source IDs. It excludes provider credentials, API keys, team logo URLs, stream checks and individual reminders. The Live TV and Sports visibility switches remain local. Use a test account to avoid syncing changes to your usual one.
- Open Settings → Live TV → Eclipse Sync to manage Live TV preference sync. Sports has its own sync control. Changes are reconciled while the app is active. Local preferences remain available offline. Check both devices with a real account before distributing a release.
- Sports alerts and reminders run during the Sports session, including its player. Do not rely on background notifications. Live scores, logos, highlights, archives and streams depend on region, feeds and provider access. No playlist, sports subscription or screenshot fixtures are bundled.
- This preview has no production signing material. Do not publish it as a regular Eclipse update.

## Building

For this signed test build, run `bash scripts/build-sports-preview.sh` from the project root. It supplies the public Eclipse service origin and allows missing tracker IDs. The server retains the private credentials. The standalone offline command in README does not configure account recovery by itself.

Use the Android toolchain specified by the project and the checked-in Gradle wrapper. Set up local.properties using local.example.properties and your own service configuration. The local build configuration, signing keys and build outputs are excluded from the source archive.

```sh
CI_USE_DEBUG_SIGNING=true ./gradlew -PeclipseUiPreview=true -PeclipseUniversalOnly=true :app:assembleFullRelease -x :app:lintVitalFullRelease
CI_USE_DEBUG_SIGNING=true ./gradlew -PeclipseUiPreview=true -PeclipseUniversalOnly=true :app:testFullReleaseUnitTest --tests 'com.nuvio.tv.EclipseSyncDefaultsTest' --tests 'com.nuvio.tv.live.*' --tests 'com.nuvio.tv.livetv.*' --tests 'com.nuvio.tv.ui.screens.home.*' --tests 'com.nuvio.tv.ui.screens.collection.*' --tests 'com.nuvio.tv.ui.screens.settings.*' --tests 'com.nuvio.tv.ui.navigation.*' --tests 'com.nuvio.tv.ui.components.StartupLoadingPolicyTest'
```

The unit tests exercise guide integration, channel selection, scoring feeds with fixtures, follows, and the existing Live TV code. Use a physical TV and your own playlist to check remote control behavior, smoothness and actual playback.

The separate EclipseSignInChecks.kt fixture runs under Robolectric with JUnit 4 and MockK. It uses simulated authentication, account recovery, device key storage and cloud storage. It checks a signed-out session, a temporary recovery outage, a guide with only an add-on, first restore with both tabs hidden, automatic uploads during an open source editor, preference edits, appearance opt-out, a second profile and a fresh install. Use worker/check-sync.mjs for the separate Worker checks with a simulated identity.

The separate EclipseSourceSwitchChecks.kt fixture runs with JUnit 4, Robolectric 4.16.1, SDK 34, native graphics and the preview Android resources. It opens the Sports panel, presses Down and OK, checks the saved playback choice and verifies that a second OK restores manual selection. SportsTuneTest exercises the game matcher with an in-memory Spurs–Knicks guide and placeholder feeds.

PerfCheck.kt is a standalone JUnit 4 fixture for Robolectric 4.16.1 with native graphics, SDK 34 and the preview's merged Android resources. Compile it with the Compose plugin as a friend of the release Kotlin classes. It exercises D-pad selection across the eight tabs and counts accesses to the input channel list on the UI thread while the real assignment panel opens and changes its selection. It uses 10,000 synthetic entries sorted in reverse order. These counts measure list reads, not wall-clock time or frame rate.

## Checking Schedule and the Sports toolbar

Run the optional Robolectric fixture with JDK 21 and Android SDK 36. This uses the desktop Conscrypt provider for the test process. The Android app keeps its original provider.

```sh
CI_USE_DEBUG_SIGNING=true ./gradlew -PeclipseUiPreview=true -PeclipseOfflinePreview=true -PeclipseUniversalOnly=true -PeclipseRemoteCheck=true :app:testFullReleaseUnitTest --tests 'com.nuvio.tv.Capture'
```

The fixture draws Schedule and Following with sample games at 1920 × 1080 and saves `app/build/Schedule.png` and `app/build/Following.png`. It checks stationary visible cards, repeated remote input in both directions, restoration across rows, missing games, and every toolbar control. It uses no provider credentials or live streams.

## Checking the Live TV player

Run com.nuvio.tv.AddonCheck in its own JUnit process with the preview-checks configuration. It uses the real Media3 source factory and a test player to simulate a container error, an HTTP failure and a missing link. It never contacts a provider. Run AddonGuidePlaybackTest for native schedule parsing, XMLTV assignment priority, channel identity, stream hints and header handling.
