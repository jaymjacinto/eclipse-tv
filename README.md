<img src="app/src/main/res/drawable-nodpi/app_logo_wordmark.png" alt="Eclipse" width="280">

# Eclipse 1.0 for Android TV and Google TV

Browse your library with a TV remote. Home puts Continue Watching first. Collections keeps your Xperience rows together on a separate screen. Choose an accent, a minimalist background and card sizes that suit your display.

Eclipse is an independent fork of [NuvioTV](https://github.com/NuvioMedia/NuvioTV). It has no affiliation with Nuvio. Bring your own media sources.

## Install or update

- **New installation** — Open the [signed APK](https://pub-e74cbec53b424efd9c1980dfee28bf83.r2.dev/Eclipse-1107.apk) on your TV after publication. Approve the Android installation prompt.
- **Existing Eclipse installation** — In Settings → About, check for updates. Both Stable and Beta carry build 1107 at launch. If Android asks you to uninstall, cancel and check the installed package and signer first.
- **Version** — About identifies this release as Eclipse 1.0. Android shows 1.1.2 (1107) to continue the version sequence from 1.1.2-rc.3 (1106).

Fresh installs use Stable. Upgrades keep the saved channel and update address, including a deliberately cleared address. Under Eclipse update address, choose Restore default and save to reconnect. To disable the feed, clear the address and save.

## Data and services

Update checks contact the configured host for the selected channel. Downloads request the APK by build number. The host receives standard web request information including the device IP address. The default host uses a Cloudflare R2 development endpoint and may be rate limited. Account sync, add-ons and metadata providers contact their respective services. Metadata requests through the Eclipse Worker can include title identifiers and search terms. Keep private API keys on the server.

This product uses the TMDB API but is not endorsed or certified by TMDB.

## Build from source

Use JDK 21, Android SDK 36 and the included Gradle wrapper. Set ANDROID_HOME to the SDK directory. For a local test build use a disposable debug signature on a separate device.

```sh
CI_USE_DEBUG_SIGNING=true ./gradlew :app:assembleFullRelease
```

For release builds, unset CI_USE_DEBUG_SIGNING. Supply your own NUVIO_RELEASE_STORE_FILE, NUVIO_RELEASE_KEY_ALIAS, NUVIO_RELEASE_STORE_PASSWORD and NUVIO_RELEASE_KEY_PASSWORD through the environment. Configure the metadata relay with the Gradle property shown below. Fork maintainers should deploy their own Worker and change the update host, application ID and feed signer check before distributing builds.

```sh
./gradlew :app:assembleFullRelease -PeclipseWorker=https://eclipse-tmdb.jaymjmedia.workers.dev
```

Run `bash scripts/check-rc.sh` with Python 3 and the Kotlin CLI. Privately signed local builds cannot update installations signed by another key.

## Source and credits

[Release instructions](RELEASE.md) · [Change history](ECLIPSE-CHANGES.txt) · [Upstream credits](README-UPSTREAM.md) · [GPL v3 license](LICENSE)

The matching [source archive](https://pub-e74cbec53b424efd9c1980dfee28bf83.r2.dev/Eclipse-1.0-source.zip) accompanies the published APK. See the included notices for third-party components.
