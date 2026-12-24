<p align="center">
  <img src="assets/eclipse/banner.png" width="100%" alt="Eclipse for Android TV and Google TV">
</p>

# Eclipse TV 1.3.1 Beta 5

**Build 1161 · Android TV and Google TV**

[Download this source ZIP](https://github.com/jaymjacinto/eclipse-tv/archive/refs/heads/beta/1.3.1-1161.zip) · [Test steps](RELEASE-1.3.1.md) · [Stable release](https://github.com/jaymjacinto/eclipse-tv/tree/main)

This is the replacement source for build 1161, based on [Beta 3](https://github.com/jaymjacinto/eclipse-tv/tree/beta/1.3.1-1159). The original build 1160 source commit is missing. This branch reconstructs the affected features and does not claim to reproduce that APK.

## Changes

- Discover shows a preview next to eight posters. Moving the selection updates the artwork and details.
- Library adds a collapsible sidebar, watch-status filters, playback progress and a layout switch. Cloud appears when enabled and configured.
- The Collections carousel skips extra logos over custom covers. Fallback backdrops can still show a separate logo.

Eclipse does not provide channels or subscriptions. Signed-in profiles share Live TV credentials. [See how source recovery works](worker/Setup-Sync.md#privacy-and-data-flow).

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
