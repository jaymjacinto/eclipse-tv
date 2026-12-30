<p align="center">
  <img src="assets/eclipse/banner.png" width="100%" alt="Eclipse for Android TV and Google TV">
</p>

# Eclipse TV 1.3.3

**Build 1222 · Android TV and Google TV**

[Download this source ZIP](https://github.com/jaymjacinto/eclipse-tv/archive/refs/heads/release/1.3.3-1222.zip) · [Build and test notes](RELEASE-1.3.3.md) · [Sports Hub notes](SPORTS-HUB.md)

This is the matching source for build 1222. It follows [1.3.2](https://github.com/jaymjacinto/eclipse-tv/tree/release/1.3.2-1206).

## Changes

- Direct Live TV channels no longer repeat the last seconds after a reconnect, and save up more video on shaky connections.
- Very large guides load. Guide downloads leave room for the channel that is playing.
- A hidden app gives its connection back to the provider.
- Program art in the guide is shown whole. Posters for shows without art are looked up by title at Cinemeta, TVmaze and TMDB unless you turn that off.
- Full names in the top menu on smaller TVs, regrouped Live TV settings, and Manage visibility for categories.
- Appearance sync settles a setting changed on two devices: the later change wins.
- Phone setup pages have a private address, links ask before installing an add-on, and plugin code needs a secure or home address.

## Changes in 1.3.2

- One press of OK or Play/Pause pauses or resumes a movie or episode.
- Up from the buttons on a movie or series page reaches Read more, which opens the full description.
- The player shows the poster of a series instead of a picture from the episode.
- Production companies without a logo show their name in dark text.

## Changes in 1.3.1

- The Sports tab shows schedules and live scores, follows teams and opens games on your own channels.
- Direct Live TV channels reconnect after a brief drop. You can pause, rewind and scan them.
- Held scrolling is smoother in Home, Sports, the guide and Settings. Release builds are optimized, so the download is smaller.
- Movie controls are just icons. Subtitles, including picture subtitles, move above them while they are open.
- Discover previews the selected title. Library has a sidebar, watch-status filters and a layout switch.
- Eclipse opens with a new animation. Graphite is a new accent and the color for new profiles and the app icon.

Eclipse does not provide channels or subscriptions. Signed-in profiles share Live TV credentials. [See how source recovery works](worker/Setup-Sync.md#privacy-and-data-flow).

## Build from source

Use JDK 21, Android SDK 36, Build Tools 36.0.0 and the included Gradle 8.13 wrapper. Set `ANDROID_HOME` to your SDK directory and run the commands from the project root.

For a standalone UI preview without service credentials, run

```sh
CI_USE_DEBUG_SIGNING=true bash ./gradlew :app:assembleFullRelease \
  -PeclipseUiPreview=true -PeclipseOfflinePreview=true
```

The preview uses a separate application ID and disables in-app updates. For a connected build, supply your own public device app IDs for `TRAKT_CLIENT_ID`, `SIMKL_CLIENT_ID` and `MDBLIST_CLIENT_ID`, plus `ECLIPSE_WORKER` with your HTTPS workers.dev origin. Set these in your environment or in an untracked `local.dev.properties` file. See [example configuration](local.example.properties) and [Worker setup](worker/Setup-Sync.md). Keep service secrets on the server.

To build the unsigned universal APK for Eclipse TV 1.3.3 (1222), leave the local FFmpeg decoder option off and run

```sh
bash ./gradlew :app:assembleFullRelease -PeclipseUniversalOnly=true -PeclipseUnsigned=true
```

Gradle writes the APK under `app/build/outputs/apk/full/release/`. Sign local builds with your own Android key. A locally signed APK cannot update the official installation. Use the preview for side-by-side testing.

## Credits and license

Eclipse is an independent fork of [Nuvio TV](https://github.com/NuvioMedia/NuvioTV). Live TV adapts [Nuvio + IPTV by homelessbrian and contributors](https://github.com/homelessbrian/NuvioPlusIPTV). See the [upstream credits](README-UPSTREAM.md) and [Live TV attribution](LIVE-TV-PORT.md). Eclipse is unaffiliated with Nuvio.

The modified Eclipse TV project is distributed under the [GNU General Public License version 3](LICENSE), without warranty. See the included third-party notices, including the [decoder notices](ffmpeg-decoder-downmix/NOTICE.md).

This product uses the TMDB API but is not endorsed or certified by TMDB.
