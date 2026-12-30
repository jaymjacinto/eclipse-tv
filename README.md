<p align="center">
  <img src="assets/eclipse/banner.png" width="100%" alt="Eclipse for Android TV and Google TV">
</p>

<p align="center">
  <a href="https://pub-e74cbec53b424efd9c1980dfee28bf83.r2.dev/Eclipse-1222.apk"><img src="assets/eclipse/install.svg" width="230" alt="Download Eclipse 1.3.3 APK (145 MB)"></a>
  &nbsp;
  <a href="https://github.com/jaymjacinto/eclipse-tv/releases/tag/v1.3.3"><img src="assets/eclipse/version.svg" width="144" alt="Stable 1.3.3, build 1222"></a>
</p>
<p align="center">
  <strong><a href="https://pub-e74cbec53b424efd9c1980dfee28bf83.r2.dev/Eclipse-1222.apk">Download 1.3.3</a></strong> &nbsp; · &nbsp;
  <a href="https://github.com/jaymjacinto/eclipse-tv/releases/tag/v1.3.3">Release notes</a> &nbsp; · &nbsp;
  <a href="https://github.com/jaymjacinto/eclipse-tv/issues/new?template=bug_report.yml">Report a bug</a>
</p>

<p align="center">
  <strong>Downloader code <a href="https://aftv.news/9396881">9396881</a></strong>
</p>

## Eclipse TV

Pick up an episode from **Continue Watching**, tune in to your own channels in **Live TV**, follow your teams in **Sports** or browse your Xperience collections in their own tab. Each viewer can choose a background, an accent color and card sizes that are easy to read from the couch.

Eclipse is an independent fork of [Nuvio TV](https://github.com/NuvioMedia/NuvioTV). Bring your own media sources. Eclipse does not host or provide media.

## New in Eclipse TV 1.3.3

- **Live TV:** Fixes channels that jumped back a few seconds, and shaky connections buffer less. Very large guides load.
- **More than one TV:** Eclipse gives its connection back to your provider when you leave the app. A source's settings show how many devices your provider allows.
- **Program art** is shown whole. When the guide has none, Eclipse looks up a poster by the show's title at Cinemeta, TVmaze and TMDB. Turn that off in **Settings → Live TV → Program artwork**.
- **Menus:** The top menu shows full names on smaller TVs, Live TV settings are regrouped, and anything you hide with **Manage visibility** can be shown again.
- **Sync:** Appearance syncs again when two TVs changed the same setting. Update Eclipse on all your TVs.
- **Safer:** Phone setup pages have a private address, and Eclipse asks before a link installs an add-on.

## New in Eclipse TV 1.3.2

- One press of **OK** or **Play/Pause** pauses or resumes a movie or episode.
- Press **Up** from the buttons on a movie or series page to reach **Read more**, then **OK** to open the full description.
- The player shows the poster of a series instead of a picture from the episode.
- Production companies without a logo show their name clearly.

## New in Eclipse TV 1.3.1

**Follow your teams in the new Sports tab.** Open **Settings → Live TV** and turn on **Show Sports** to see schedules and live scores. Open a game on one of your own channels.

- Direct Live TV channels reconnect after a brief drop. You can pause and rewind them. In full screen, press **OK**, then hold **−10s** or **+10s** to scan.
- Held scrolling is smoother in Home, Sports, the guide and Settings. The download is smaller too.
- Movie and series controls are just icons. Subtitles move above them while they are open.
- Discover previews the selected title. Library has a sidebar, watch-status filters and a choice of posters or wide cards.
- Eclipse opens with a new animation. Graphite is a new accent and the color for new profiles and the app icon. Your profiles keep their colors, and an icon you picked stays.

**Updating from 1.2.3 or later?** Install 1.3.3 over your current version to keep your profiles and settings. Update Eclipse on your other TVs before you sync a profile that uses Graphite. Preview builds are separate apps.

## Live TV

**Watch Live TV while you browse the guide.** Open **Settings → Live TV**, enable **Show Live TV** and add your own M3U playlist or Xtream Codes account under **Sources**. Add extra XMLTV guides there too.

- Press **OK** to tune in. Hold **OK** for channel options.
- Move or hide groups together, change the row size and filter out channels without a current listing.
- Check **Sources → Guide artwork coverage** to see which guides provide images. Choose optional poster lookups under **Guide & display → Program artwork**.

Eclipse does not provide channels or subscriptions. Signed-in profiles on the same account share Live TV sources and credentials. Editing or removing a source affects all profiles.

## Eclipse Sync

**Eclipse Sync** is now in **Settings → Accounts** for every profile. Compare your local and cloud settings side by side. Choose which categories to transfer and see which TV saved the latest copy when available.

1. On the TV you want to copy from, select **Save to cloud** and confirm.
2. On the other TV, open the same Nuvio account and profile. Select **Refresh** and check the copy code and settings.
3. Select **Restore to this TV** and confirm. Categories you skip stay unchanged.

## Moving from 1.2.2

**Install Eclipse TV alongside Eclipse. Keep your old app until you’ve checked your profiles.** The signing key changed, so this release uses a separate Android package. Your existing app will stay on 1.2.2.

1. In Eclipse 1.2.2, open **Settings → Appearance → Eclipse Sync** on each profile you want to move. Choose **Sync now** and wait for confirmation. If you previously saved your settings to Nuvio, you can skip this step.
2. Install **Eclipse TV** with Downloader code **9396881**. Sign in to the same Nuvio account and open the same profile. Eclipse TV checks for saved appearance settings when you first open each profile.
3. To retry, open **Settings → Accounts → Eclipse Sync → Restore to this TV**. Newer Eclipse TV settings take priority. Turn on **Auto sync** separately for each TV and profile if you want future changes to sync.

Local-only settings and sign-ins stay in the original installation. Reconnect services as needed. [Get Eclipse 1.2.2 again](https://pub-e74cbec53b424efd9c1980dfee28bf83.r2.dev/Eclipse-1120.apk) · [Previous release notes](https://github.com/jaymjacinto/eclipse-tv/releases/tag/v1.2.2)

## Appearance options

- Choose banners, posters or either mixed layout for Home. Set the two sizes separately or open **Cinematic Home** to adjust individual rows.
- Browse compact Collections banners with angled neighbors and animated Xperience artwork where available.
- Choose a transparent, glass, solid or adaptive navigation bar. Select the Eclipse logo to open About.
- Settings follows your accent color. Find your trackers and TMDB under **Connections**.

**Tracking.** Open **Settings → Connections → Tracking** to connect Trakt, SIMKL or MDBList with a code on your TV. Choose your Library and Continue Watching sources separately. Connected services may receive playback activity even when another service supplies the rows.

**Profile startup.** Under **Settings → Accounts → Profiles**, skip the picker when there’s one unlocked profile or remember the last profile you used. PIN protection still applies.

## Artwork and customization

**Original Home backdrops.** Continue Watching and catalog rows now show the selected title’s dedicated backdrop. TMDB artwork can load before credits, ratings and trailers finish.

**Mix banners and posters.** Open **Settings → Appearance → Collections** and choose **Custom**. Preview the size and format for each Xperience row, then choose **Save**. You can also select Automatic, Banners or Posters for every row. If Collections is empty, check the synced Xperience folders on that profile.



## Explore the interface

<table>
<tr>
<td width="50%"><a href="assets/eclipse/Home.png"><img src="assets/eclipse/Home.png" width="100%" alt="Home with a featured movie above rows of titles"></a><br><strong>Home</strong> · See what’s new and what’s left to watch.</td>
<td width="50%"><a href="assets/eclipse/LiveTV.png"><img src="assets/eclipse/LiveTV.png" width="100%" alt="Live TV guide with channels, a timeline and the selected program"></a><br><strong>Live TV</strong> · Browse the guide on your own channels.</td>
</tr>
<tr>
<td width="50%"><a href="assets/eclipse/Sports.png"><img src="assets/eclipse/Sports.png" width="100%" alt="Sports schedule with live games, scores and time remaining"></a><br><strong>Sports</strong> · See what’s on and open a game.</td>
<td width="50%"><a href="assets/eclipse/Following.png"><img src="assets/eclipse/Following.png" width="100%" alt="Following page with a featured live game above rows of followed teams"></a><br><strong>Following</strong> · Keep your teams’ games together.</td>
</tr>
<tr>
<td width="50%"><a href="assets/eclipse/Discover.png"><img src="assets/eclipse/Discover.png" width="100%" alt="Discover with a preview of the selected movie beside a grid of posters"></a><br><strong>Discover</strong> · Preview a title before you open it.</td>
<td width="50%"><a href="assets/eclipse/Settings.png"><img src="assets/eclipse/Settings.png" width="100%" alt="Settings with sections for appearance, playback, Live TV and accounts"></a><br><strong>Settings</strong> · Set up each profile your way.</td>
</tr>
</table>

*Screens from Eclipse TV 1.3.1. The films are Creative Commons or public domain; channels and scores are samples. Colors depend on the accent you choose.*

<sub>Film artwork: *Sintel*, *Tears of Steel* and *Big Buck Bunny* © Blender Foundation, [CC BY 3.0](https://creativecommons.org/licenses/by/3.0/). *Cosmos Laundromat* © Blender Foundation, *Sol Levante* and *Meridian* © Netflix, [CC BY 4.0](https://creativecommons.org/licenses/by/4.0/). Artwork is cropped, and the posters for the last three are film stills with the title added. Posters for *Charade*, *His Girl Friday*, *The Gold Rush* and *Metropolis* are public domain, from Wikimedia Commons.</sub>

## Install on your TV

<img align="right" src="assets/eclipse/release-qr.png" width="144" alt="QR code for the latest GitHub release">

1. Open **Downloader** on your Android TV or Google TV.
2. Enter **[9396881](https://aftv.news/9396881)** in the URL field and select **Go**.
3. When `Eclipse-Latest.apk` finishes downloading, select **Install**, then **Open**.

You can also [download the signed 1.3.3 APK](https://pub-e74cbec53b424efd9c1980dfee28bf83.r2.dev/Eclipse-1222.apk) and transfer it to your TV. Scan the QR code to open the [latest release](https://github.com/jaymjacinto/eclipse-tv/releases/latest) on your phone.

<br clear="right">

### Updating Eclipse TV

On Eclipse TV 1.2.3 or later, open **Settings → System → About → Check for updates** for future releases. If Android asks you to uninstall the old app, cancel and check the package name before continuing.

<details>
<summary>Version, compatibility and APK verification</summary>

Android shows **1.3.3 (1222)**. The universal APK includes ARM64, ARMv7, x86 and x86_64.

- Package ID is <code>com.jaymjacinto.eclipse.tv</code>.
- File size is 144,991,838 bytes.
- Signing certificate SHA-256 is <code>8c198569438d030ec870e372854bf0152a73970cf5c0af0de19d1bc8948e3446</code>.
- SHA-256 for <code>Eclipse-1222.apk</code>

```text
b924786467cbb1568e631a7a73b6f2ef60206418c11c091b196ace9fef26f070
```

</details>

## Trakt integration

Eclipse TV uses Trakt but is not endorsed or certified by Trakt.

Sign in from **Settings → Connections → Tracking**. See the [Eclipse TV privacy policy](https://github.com/jaymjacinto/eclipse-tv/blob/release/1.3.3-1222/PRIVACY.md) for details about account linking, playback tracking and disconnecting.

## Help and feedback

[Search open issues](https://github.com/jaymjacinto/eclipse-tv/issues) or [file a bug report](https://github.com/jaymjacinto/eclipse-tv/issues/new?template=bug_report.yml). Include the TV model, Android version, Eclipse build and steps to reproduce the problem. Remove email addresses, sign-in codes, tokens and private source URLs from screenshots and logs.

<details>
<summary>Update settings and privacy</summary>

Under **Settings → System → About → Eclipse update address**, choose **Restore default** and save to reconnect. Clear the address and save to disable the feed.

Eclipse Sync sends the selected preferences and hashed row identifiers to Nuvio for the signed-in profile. A random six-character code per profile and installation helps identify which TV saved a copy. This version reads existing profile settings during migration and saves future changes separately from 1.2.2. Performance mode, playback preferences, credentials and viewing history are excluded from this record. Disabling a category leaves its existing cloud copy in place.

Update checks contact the configured host for the selected channel. Downloads request the APK by build number. The host receives standard web request information including the device IP address. The default host uses a Cloudflare R2 development endpoint and may be rate limited. Account sync, add-ons and metadata providers contact their respective services. Metadata requests through the Eclipse Worker can include title identifiers and search terms. Keep private API keys on the server.


</details>

<details>
<summary>Build Eclipse from source</summary>

The 1.3.3 source is on the [release/1.3.3-1222 branch](https://github.com/jaymjacinto/eclipse-tv/tree/release/1.3.3-1222), with its own [build and test notes](https://github.com/jaymjacinto/eclipse-tv/blob/release/1.3.3-1222/RELEASE-1.3.3.md). The steps below are for the 1.3.0 source on this branch.

Use JDK 21, Android SDK 36 and the included Gradle wrapper. Set ANDROID_HOME to the SDK directory.

For a connected preview, set `TRAKT_CLIENT_ID`, `SIMKL_CLIENT_ID` (AUTH V2 device code), `MDBLIST_CLIENT_ID` and `ECLIPSE_WORKER` in the environment or an untracked `local.dev.properties` file. Use public device app IDs and the HTTPS origin of your TMDB Worker. Keep your TMDB key on the Worker and leave client secrets out of the app.

This command builds a separate preview with in-app updates disabled. Keep the same signing key to update an existing preview.

```sh
CI_USE_DEBUG_SIGNING=true bash ./gradlew :app:assembleFullRelease -PeclipseUiPreview=true
```

Connected previews require all four values. For a UI test that deliberately omits integrations, add `-PeclipseOfflinePreview=true` to allow missing values.

For release builds, unset CI_USE_DEBUG_SIGNING. Supply your own NUVIO_RELEASE_STORE_FILE, NUVIO_RELEASE_KEY_ALIAS, NUVIO_RELEASE_STORE_PASSWORD and NUVIO_RELEASE_KEY_PASSWORD through the environment. The Gradle property below overrides the configured Worker origin. Fork maintainers should deploy their own Worker and change the update host, application ID and feed signer check before distributing builds.

```sh
bash ./gradlew :app:assembleFullRelease -PeclipseWorker=https://eclipse-tmdb.your-subdomain.workers.dev
```

To sign separately, build with `-PeclipseUnsigned=true` and leave `CI_USE_DEBUG_SIGNING` unset. The unsigned APK must be signed and verified before distribution.

Run `bash scripts/check-rc.sh` with Python 3 and the Kotlin CLI. Privately signed local builds cannot update installations signed by another key.

</details>

## Credits and license

Live TV adapts [Nuvio + IPTV by homelessbrian and contributors](https://github.com/homelessbrian/NuvioPlusIPTV). See [Live TV attribution](LIVE-TV-PORT.md) for the upstream revision and integration details.

Eclipse builds on the work of the [Nuvio TV contributors](https://github.com/NuvioMedia/NuvioTV/graphs/contributors) and is independently maintained. Eclipse is unaffiliated with Nuvio.

This product uses the TMDB API but is not endorsed or certified by TMDB.

[Release instructions](RELEASE.md) · [Change history](ECLIPSE-CHANGES.txt) · [Upstream credits](README-UPSTREAM.md) · [GPL v3 license](LICENSE)

The matching [source for 1.3.3](https://github.com/jaymjacinto/eclipse-tv/archive/refs/heads/release/1.3.3-1222.zip) accompanies the published APK. The [1.3.0 source archive](https://pub-e74cbec53b424efd9c1980dfee28bf83.r2.dev/Eclipse-1.3.0-1152-source.zip) is still available. See the included notices for third-party components.
