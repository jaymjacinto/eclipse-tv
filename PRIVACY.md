# Eclipse TV privacy policy

Updated December 30, 2026

Eclipse TV is an independent Android TV and Google TV app based on Nuvio TV. This policy covers the app, including optional Trakt, SIMKL and MDBList connections. Available services vary by build and by the features you enable.

## On your TV

Eclipse stores profile preferences, library items, viewing history, playback positions, cached artwork and service sign-in information on your device. It uses these to display your library, resume playback and keep you signed in. If you enable Android TV home screen integration, titles and artwork may appear outside the app where other people using the TV can see them.

## Live TV add-on program guides

With Live TV and installed TV add-ons enabled, Public guide defaults to Automatic. Eclipse may request regional schedule files from [EPGShare01](https://epgshare01.online/) to fill missing listings. The service receives the selected file name, your IP address and the Eclipse TV user agent. Eclipse matches channel names on the TV. These requests omit your add-on link, channel list, account credentials and viewing history. Eclipse caches schedules locally in encrypted storage.

Choose **Settings → Live TV → Sources → Public guide → Off** to stop automatic public guide requests for the profile on this TV. Separately configured XMLTV guides have their own settings.

## Live TV program art

When your guide has no picture for a show, Eclipse looks up a poster by the show's title, and by year when the guide gives one. It asks Cinemeta, TVmaze and TMDB through the Eclipse metadata relay. These requests omit your playlist, channel names and provider login. They are on by default since version 1.3.3.

Choose **Settings → Live TV → Program artwork** to turn each one off.

## Trakt

Eclipse TV uses Trakt but is not endorsed or certified by Trakt.

To connect, approve the code shown on your TV on Trakt’s website. You enter your Trakt credentials there. Eclipse stores access and refresh tokens and account identifiers such as your Trakt username in the active profile’s local storage.

When connected, Eclipse can retrieve your watch history, playback progress, watchlist and personal lists. Playback tracking sends movie or episode identifiers, playback events and progress to Trakt. Marking titles watched or editing lists can change your Trakt account. Browsing can also request public data such as related titles and comments. Trakt handles this information under its privacy policy.

Disconnecting Trakt in Eclipse clears local authorization and requests token revocation. If the TV was offline or the request failed, review connected apps in your Trakt account and revoke access there. Disconnecting does not erase history or lists already saved on Trakt.

## SIMKL and MDBList

You can link each service by approving a code on its website. Eclipse stores authorization tokens for the active profile. Connected trackers can receive title and episode identifiers, playback progress and watched activity even if you select another source for Library or Continue Watching. Eclipse may retrieve lists and history or send changes you make to supported lists. Each service processes these details under its own privacy policy.

Disconnect services you no longer want to use in Settings → Connections → Tracking. You can also revoke access on the provider’s website. Previously synced activity may remain there.

## Other services

- **Account sync.** When you use a Nuvio account, the account service can store profiles, preferences, library items, watch activity, add-on configuration and supported provider credentials so your settings work across devices. What syncs depends on the profile and selected services. Eclipse TV checks for previously synced appearance settings when you first open a signed-in profile. It can read your original Eclipse settings. New appearance changes sync to a separate record when you choose to sync or enable automatic sync. When Eclipse TV saves a cloud copy, it can also store a random six-character code for that profile on that installation and a fingerprint of the saved revision. This helps you identify which TV saved the copy. The code is independent of your device serial number.
- **Search, artwork and playback.** Metadata providers such as TMDB, the Eclipse metadata relay, add-ons and media servers may receive search terms, title identifiers, language preferences and requests for images, subtitles or playback. Configured providers may also receive credentials needed for their service. Choose providers you trust.
- **Updates.** Checking for updates contacts the configured update host. Downloads request a specific app build. Clear the Eclipse update address under Settings → About to disable the feed.
- **Diagnostics.** In builds configured for Sentry, enabling error reporting can send crash details, device and app versions and recent diagnostic events to Sentry.

Services you contact can see your IP address and request details. Each service controls its own storage and retention. Review its privacy settings before connecting.

## Removing data and getting help

Device data can remain until replaced, cleared or removed. To remove all local profiles, cached data and sign-ins, use Android TV’s app settings to clear Eclipse TV storage. This resets the app for everyone on that device. Data on connected services can return when you sign in again. To remove remote records, use the relevant service’s account controls or contact that provider.

For privacy questions, [contact the maintainer through GitHub Issues](https://github.com/jaymjacinto/eclipse-tv/issues). Issues are public. Keep personal details, sign-in codes, private URLs, tokens and unredacted logs out of posts.
