<p align="center">
  <img src="assets/eclipse/banner.png" width="100%" alt="Eclipse for Android TV and Google TV">
</p>

<p align="center">
  <a href="https://pub-e74cbec53b424efd9c1980dfee28bf83.r2.dev/Eclipse-1120.apk"><img src="assets/eclipse/install.svg" width="230" alt="Download Eclipse 1.2.2 APK (156 MB)"></a>
  &nbsp;
  <a href="RELEASE.md"><img src="assets/eclipse/version.svg" width="144" alt="Stable 1.2.2, build 1120"></a>
</p>
<p align="center">
  <strong><a href="https://pub-e74cbec53b424efd9c1980dfee28bf83.r2.dev/Eclipse-1120.apk">Download 1.2.2</a></strong> &nbsp; · &nbsp;
  <a href="RELEASE.md">Release notes</a> &nbsp; · &nbsp;
  <a href="https://github.com/jaymjacinto/eclipse-tv/issues/new?template=bug_report.yml">Report a bug</a>
</p>

<p align="center">
  <strong>Downloader code <a href="https://aftv.news/9396881">9396881</a></strong>
</p>

## Eclipse TV

Pick up an episode from **Continue Watching**, browse your Xperience collections in their own tab, or switch profiles with your remote. Each viewer can choose a background, an accent color and card sizes that are easy to read from the couch.

Eclipse is an independent fork of [Nuvio TV](https://github.com/NuvioMedia/NuvioTV). Bring your own media sources. Eclipse does not host or provide media.

## New in Eclipse 1.2.2

**Tracking.** Open **Settings → Tracking** to connect Trakt, SIMKL or MDBList with a code on your TV. Choose your Library and Continue Watching sources separately. Connected services may receive playback activity even when another service supplies the rows.

**Profile startup.** Under **Settings → Profiles**, skip the picker when there’s one unlocked profile or remember the last profile you used. PIN protection still applies.

## Artwork and customization

**Original Home backdrops.** Continue Watching and catalog rows now show the selected title’s dedicated backdrop. TMDB artwork can load before credits, ratings and trailers finish.

**Sync your setup.** Sign into Nuvio, choose any profile and open **Settings → Appearance → Eclipse Sync**. Start on the TV you want to copy. Choose **Sync now**, wait for confirmation, then select **Restore** on the second TV using the same account and profile. Turn on **Automatic** on each TV for future changes. On first sync, existing cloud choices take priority. To deliberately replace them, select **Upload**.

**Mix banners and posters.** Open **Settings → Appearance → Collections** and choose **Custom**. Preview the size and format for each Xperience row, then choose **Save**. You can also select Automatic, Banners or Posters for every row. If Collections is empty, check the synced Xperience folders on that profile.

**After updating**, Home shows a short introduction once. Press **Got it** or **Back** to dismiss it.

## Explore the interface

<table>
<tr>
<td width="50%"><a href="assets/eclipse/Home.png"><img src="assets/eclipse/Home.png" width="100%" alt="Home with a featured title above the Continue Watching row"></a><br><strong>Home</strong> · See what’s left to watch.</td>
<td width="50%"><a href="assets/eclipse/Collections.png"><img src="assets/eclipse/Collections.png" width="100%" alt="Collections arranged in separate Streaming and Genres rows"></a><br><strong>Collections</strong> · Browse your Xperience rows.</td>
</tr>
<tr>
<td><a href="assets/eclipse/Movie.png"><img src="assets/eclipse/Movie.png" width="100%" alt="Movie details with a synopsis, playback controls and cast portraits"></a><br><strong>Movies</strong> · Explore the cast or watch a trailer.</td>
<td><a href="assets/eclipse/Series.png"><img src="assets/eclipse/Series.png" width="100%" alt="Series details with season selection and episode thumbnails"></a><br><strong>Series</strong> · Choose a season or resume an episode.</td>
</tr>
</table>

*Design concepts from development. The released interface and available artwork can vary.*

## Install on your TV

<img align="right" src="assets/eclipse/release-qr.png" width="144" alt="QR code for the latest GitHub release">

1. Open **Downloader** on your Android TV or Google TV.
2. Enter **[9396881](https://aftv.news/9396881)** in the URL field and select **Go**.
3. When `Eclipse-Latest.apk` finishes downloading, select **Install**, then **Open**.

You can also [download the signed 1.2.2 APK](https://pub-e74cbec53b424efd9c1980dfee28bf83.r2.dev/Eclipse-1120.apk) and transfer it to your TV. Scan the QR code to open the [latest release](https://github.com/jaymjacinto/eclipse-tv/releases/latest) on your phone.

<br clear="right">

### Already using Eclipse?

Open **Settings → About → Check for updates**. Fresh installs start on Stable. Upgrades keep your saved channel and update address. If Android asks you to uninstall, cancel and check the installed package and signing certificate before continuing.

<details>
<summary>Version, compatibility and APK verification</summary>

Android shows **1.2.2 (1120)**. The universal APK includes ARM64, ARMv7, x86 and x86_64.

- Package ID is <code>tv.eclipse.preview.cinema</code>.
- File size is 156,317,054 bytes.
- SHA-256 for <code>Eclipse-1120.apk</code>

```text
6893dae01d4bc3168858c18366b8a3199dee8760e87322272b1a4b1d105ab79b
```

</details>

## Trakt integration

Eclipse TV uses Trakt but is not endorsed or certified by Trakt.

Sign in from **Settings → Tracking**. See the [Eclipse TV privacy policy](PRIVACY.md) for details about account linking, playback tracking and disconnecting.

## Help and feedback

[Search open issues](https://github.com/jaymjacinto/eclipse-tv/issues) or [file a bug report](https://github.com/jaymjacinto/eclipse-tv/issues/new?template=bug_report.yml). Include the TV model, Android version, Eclipse build and steps to reproduce the problem. Remove email addresses, sign-in codes, tokens and private source URLs from screenshots and logs.

<details>
<summary>Update settings and privacy</summary>

Under **Settings → About → Eclipse update address**, choose **Restore default** and save to reconnect. Clear the address and save to disable the feed.

Eclipse Sync sends the selected preferences and hashed row identifiers to Nuvio for the signed-in profile. It uses a separate settings record. Performance mode, playback preferences, credentials and viewing history are excluded from this record. Disabling a category leaves its existing cloud copy in place.

Update checks contact the configured host for the selected channel. Downloads request the APK by build number. The host receives standard web request information including the device IP address. The default host uses a Cloudflare R2 development endpoint and may be rate limited. Account sync, add-ons and metadata providers contact their respective services. Metadata requests through the Eclipse Worker can include title identifiers and search terms. Keep private API keys on the server.


</details>

<details>
<summary>Build Eclipse from source</summary>

Use JDK 21, Android SDK 36 and the included Gradle wrapper. Set ANDROID_HOME to the SDK directory. For a local test build use a disposable debug signature on a separate device.

```sh
CI_USE_DEBUG_SIGNING=true bash ./gradlew :app:assembleFullRelease
```

Set your own public `TRAKT_CLIENT_ID`, `SIMKL_CLIENT_ID` (AUTH V2 device code) and `MDBLIST_CLIENT_ID` in your environment or untracked `local.properties` before building. For release builds, unset CI_USE_DEBUG_SIGNING. Supply your own NUVIO_RELEASE_STORE_FILE, NUVIO_RELEASE_KEY_ALIAS, NUVIO_RELEASE_STORE_PASSWORD and NUVIO_RELEASE_KEY_PASSWORD through the environment. Configure the metadata relay with the Gradle property shown below. Fork maintainers should deploy their own Worker and change the update host, application ID and feed signer check before distributing builds.

```sh
bash ./gradlew :app:assembleFullRelease -PeclipseWorker=https://your-worker.example.com
```

Run `bash scripts/check-rc.sh` with Python 3 and the Kotlin CLI. Privately signed local builds cannot update installations signed by another key.

</details>

## Credits and license

Eclipse builds on the work of the [Nuvio TV contributors](https://github.com/NuvioMedia/NuvioTV/graphs/contributors) and is independently maintained. Eclipse is unaffiliated with Nuvio.

This product uses the TMDB API but is not endorsed or certified by TMDB.

[Release instructions](RELEASE.md) · [Change history](ECLIPSE-CHANGES.txt) · [Upstream credits](README-UPSTREAM.md) · [GPL v3 license](LICENSE)

The matching [source archive](https://pub-e74cbec53b424efd9c1980dfee28bf83.r2.dev/Eclipse-1.2.2-1120-source.zip) accompanies the published APK. See the included notices for third-party components.
