# Eclipse Live TV preview 3 · build 1136

This build uses the separate Android package `tv.eclipse.preview.live130`. The stable Eclipse installation and updater remain independent. No provider, stream, or program data comes with the preview.

## What changed since Preview 2

- The original Eclipse wordmark stays on the left whenever the navigation bar is visible. The existing tab order is unchanged.
- Saved channels open before guide restoration. Separate channel and XMLTV jobs keep the current guide usable during synchronization. Failed requests retain previously loaded data. Switching off Live TV cancels provider jobs and removes the tab.
- The guide shows a two-hour window, a time line, live progress and up to eight rows at compact density with the information area visible. Press Up above the first channel for search, categories and time controls. Back returns from a later time to now.
- Hold OK on a category to change its order. Hold it on a channel for favorites, channel details, groups, guide matching and playback preferences. Future listings open program information. Watch live always tunes the current broadcast.
- Open Settings → Live TV. Choose a section with OK, then move right. Guide & display includes density, text, logos, numbers, sidebar and program information. Playback includes startup, preview, overlay duration, retry and stream format. Automatic refresh checks run while the guide is active, including full-screen playback.
- The player can expand a preview without the old fixed wait. If retries are exhausted, OK requests another attempt.

## First run

1. Open Settings → Live TV and switch on Show Live TV. This adds Live TV after Home for the selected profile. Switch it off to hide the tab without removing sources or favorites.
2. Choose Add a source. Enter an HTTP(S) M3U URL, or use the server base URL and credentials for Xtream Codes. Enter the server address with its scheme and port. Eclipse checks account status via player_api.php and asks for live categories and streams. It uses get.php for playlist-only providers when the live API is unavailable. An explicit account rejection or expiry stops the request. Channels can load even if the XMLTV guide fails.
3. An M3U header can supply the guide URL. You can also enter a guide URL with the playlist or add a separate XMLTV source. Plain XML and gzip are supported. Channels without listings can still play.
4. Select Live TV in the top navigation. Press Up at the top of a list or Back from the current guide time to return to the bar.

The Open Settings button in the empty guide goes straight to the Live TV panel. If upgrading from Preview 1, keep the existing source and choose Refresh channels & guide. When you need a different user agent, open your source and choose Edit. Use the value recommended by your provider. Auto mode reads the allowed output formats from Xtream. You can also select MPEG-TS or HLS.

For phone entry, select Scan QR code on a trusted home network. The TV opens a temporary HTTP form for five minutes. The form is unencrypted on the LAN. Use remote entry on shared networks. Choose M3U link, Xtream or EPG only. The name defaults to the server host. Review the proposed source and press Save on the TV. The phone confirms delivery only. Check the channel count on the TV. Use HTTPS provider addresses where available.

## Remote

| From | Input | Action |
| --- | --- | --- |
| Guide | Up or Down | Highlight a channel. A muted preview follows when enabled. |
| Guide | Left at the current time | Open groups. Use Up or Down and OK to change groups. |
| Guide | Right or Left | Browse in 30-minute increments and return with Back. |
| Guide or channel list | Hold OK or press Menu | Favorite, assign guide, manage groups, reorder favorites or a custom group, select an alternate stream, or hide a channel. |
| Guide or channel list | OK | Watch the live channel. Future listings are informational. |
| Full screen | Up or Down | Change the playing channel. |
| Full screen | Left | Browse channels while the current stream keeps playing. |
| Channel overlay | Left or Right | Browse groups or expand the highlighted schedule. |
| Full screen | Back | Return to the guide. Back closes an open overlay first. |

The guide prefers the XMLTV channel icon and falls back to the playlist logo. Automatic guide matching tries the station ID before an unambiguous normalized name. Use Assign guide to correct a match. The Live & upcoming group appears when the imported schedule contains recognizable sports events in the next 24 hours.

## Profile data

Eclipse stores source details locally using Android Keystore-backed encryption. Each account and profile has independent Live TV settings. The optional manual Live TV preference backup includes favorites, hidden channels, groups, station assignments and guide and playback choices. It excludes source URLs, provider credentials, recent channels, and the navigation toggle. Use the same sources on both TVs for the assignments to apply. Upload and restore require a signed-in account and a backend that accepts the separate Live TV namespace.

## Local cache and limits

Encrypted SQLite pages are partitioned by account, viewer and source. Android Keystore protects the page key. Data is read in batches and decoded in memory. A failed or expired cache read falls back to the provider. The app ignores snapshots older than seven days. A manual refresh can contact every source. Image loading uses the app image loader.

Each M3U playlist has a limit of 60,000 streams. Each XMLTV feed retains up to 155,000 listings overlapping the last hour and next 48 hours. These limits do not guarantee enough memory for multiple huge providers on every TV. Manual ordering supports a prefix of up to 1,500 channels or categories. Search shows the first 30 matches. Hide is reversible in Channels & groups through Show hidden channels.

## Development

Use Android SDK 36, the project's normal build setup, and a preview signing key. A development preview can be assembled with the following command.

```sh
CI_USE_DEBUG_SIGNING=true ./gradlew :app:assembleFullRelease -PeclipseUiPreview=true -PeclipseOfflinePreview=true -PuseLocalFfmpegDecoder=false
```

Run GuideTest, LiveRegressionTest, XtreamTest and SettingsCatalogTest with the full variant. Test on a clean TV and with two profiles. Verify add, edit, remove, playback, focus return, channel switching, preview off, guide refresh, unavailable streams, XMLTV without logos, settings below the fold, and relaunch. Review provider-specific behavior, cloud namespace support and memory usage on large playlists before considering a stable rollout.
