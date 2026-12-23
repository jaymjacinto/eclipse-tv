<p align="center">
  <img src="assets/eclipse/banner.png" width="100%" alt="Eclipse for Android TV and Google TV">
</p>

# Eclipse TV 1.3.1 Beta 3

**Build 1159 · December 23, 2026 · Android TV and Google TV**

[Download the signed APK](https://pub-e74cbec53b424efd9c1980dfee28bf83.r2.dev/Eclipse-1159.apk) · [Download the matching source ZIP](https://github.com/jaymjacinto/eclipse-tv/archive/refs/heads/beta/1.3.1-1159.zip) · [Release notes and test steps](RELEASE-1.3.1.md)

This branch contains the modified Eclipse TV project for build 1159. For the stable release, visit [main](https://github.com/jaymjacinto/eclipse-tv/tree/main). Bring your own media sources. Eclipse does not provide channels or subscriptions.

## What changed

- **Collections and Settings** — Move up and down between groups with a slide transition. Each group remembers its selected card. Settings prepares nearby rows as you scroll.
- **Live TV setup** — Scan once and send several playlists or guides from your phone. Review the pending sources on your TV and choose **Save all**. The local form uses unencrypted HTTP for up to five minutes. Use trusted Wi-Fi.
- **Account sharing** — Signed-in profiles share Live TV sources, including provider credentials. Editing or deleting a source affects everyone on the account. Favorites and viewing history stay separate. [How source recovery works](worker/Setup-Sync.md#privacy-and-data-flow)
- **Guide and playback** — Multiple guides can fill gaps in listings and artwork. The player adds ten-second jumps and a timeline with chapter marks when available.

[Report a problem](https://github.com/jaymjacinto/eclipse-tv/issues/new?template=bug_report.yml) with your TV model, Android version and steps to reproduce it. Remove account details, provider URLs and tokens from screenshots and logs.

## Verify the download

The official APK has package ID `com.jaymjacinto.eclipse.tv`, version `1.3.1-beta.3` and version code `1159`. Its size is 166,851,090 bytes. The SHA-256 checksum of the signed APK is

```text
5a6fea03414a8691ab3137050f0a7ce71e89dcdb1426a60badd999d12f44cd96
```

## Build from source

Use JDK 21, Android SDK 36, Build Tools 36.0.0 and the included Gradle 8.13 wrapper. Set `ANDROID_HOME` to your SDK directory and run the commands from the project root.

For a standalone UI preview without service credentials, run

```sh
CI_USE_DEBUG_SIGNING=true bash ./gradlew :app:assembleFullRelease \
  -PeclipseUiPreview=true -PeclipseOfflinePreview=true
```

The preview uses a separate application ID and disables in-app updates. For a connected build, supply your own public device app IDs for `TRAKT_CLIENT_ID`, `SIMKL_CLIENT_ID` and `MDBLIST_CLIENT_ID`, plus `ECLIPSE_WORKER` with your HTTPS workers.dev origin. Set these in your environment or in an untracked `local.dev.properties` file. See [example configuration](local.example.properties) and [Worker setup](worker/Setup-Sync.md). Keep service secrets on the server.

To build the unsigned universal APK with the Beta 3 package ID and version, leave the local FFmpeg decoder option off and run

```sh
bash ./gradlew :app:assembleFullRelease -PeclipseUniversalOnly=true -PeclipseUnsigned=true
```

Gradle writes the APK under `app/build/outputs/apk/full/release/`. Sign local builds with your own Android key. A locally signed APK cannot update the official installation. Use the preview for side-by-side testing.

## Credits and license

Eclipse is an independent fork of [Nuvio TV](https://github.com/NuvioMedia/NuvioTV). Live TV adapts [Nuvio + IPTV by homelessbrian and contributors](https://github.com/homelessbrian/NuvioPlusIPTV). See the [upstream credits](README-UPSTREAM.md) and [Live TV attribution](LIVE-TV-PORT.md). Eclipse is unaffiliated with Nuvio.

The modified Eclipse TV project is distributed under the [GNU General Public License version 3](LICENSE), without warranty. See the included third-party notices, including the [decoder notices](ffmpeg-decoder-downmix/NOTICE.md).

This product uses the TMDB API but is not endorsed or certified by TMDB.
