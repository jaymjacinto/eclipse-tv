# Eclipse TV 1.3.2 (1206)

A fix release for both update channels, built on 1.3.1 (1203). It keeps the `com.jaymjacinto.eclipse.tv` package. Sign it with the existing production certificate. Nothing is published automatically.

## Fixes

- The press that pauses or resumes a movie or episode no longer reaches the on-screen button as well, which undid it. See `HandledPress.kt`.
- The player shows the poster of a series, never the episode still.
- Up from the buttons on the details page reaches the description when it is cut off. OK opens the full text.
- Production companies without a logo on TMDB show their name in dark text, on up to two lines.

`preview-checks/PlayPauseTest.kt` and `preview-checks/ReadMoreTest.kt` drive the real screens with remote presses.

## Build

Follow [RELEASE-1.3.1.md](RELEASE-1.3.1.md). The commands, public IDs and Gradle heap are the same.

## Before distribution

- Install it over 1203 on a TV with the same certificate. Check profiles, playlists, history and tracking accounts.
- Push the matching source to `release/1.3.2-1206` before the update feeds change. The release notes in the app link to it.
