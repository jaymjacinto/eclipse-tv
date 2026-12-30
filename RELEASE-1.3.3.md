# Eclipse TV 1.3.3 (1222)

A fix release for both update channels, built on 1.3.2 (1206). It keeps the `com.jaymjacinto.eclipse.tv` package. Sign it with the existing production certificate. Nothing is published automatically.

## Changes

- Live TV: repeated video after a reconnect is skipped, refills grow after repeated stops, HLS plays first and MPEG-TS is the backup. Program art is shown whole: the guide picture in its own shape, then a fallback poster (on by default now), then the channel logo.
- A hidden app gives its provider connection back after 3 seconds. Connection limits are named and retried slowly.
- Guides are saved before they are read, so files over 400 MB load. Unchanged guides are not downloaded again. Downloads slow down while a channel plays.
- The top menu fits smaller TVs. Live TV settings are regrouped. Hidden channels and categories can be shown again. Channels hidden in Live TV stay available in Sports.
- Appearance sync: the later change wins, and unknown newer values are kept.
- Security: `PhoneSetupServer.kt`, `KnownCertificates.kt`, `CodeDownloads.kt` and `AddonLinkDialog.kt`.

A server that once had a genuine certificate and later switches to a self-signed one is refused until the app's data is cleared.

## Build

Follow [RELEASE-1.3.1.md](RELEASE-1.3.1.md). The commands, public IDs and Gradle heap are the same.

## Before distribution

- Install it over 1206 on a TV with the same certificate. Check profiles, playlists, history and tracking accounts.
- Push the matching source to `release/1.3.3-1222` before the update feeds change. The release notes in the app link to it.
