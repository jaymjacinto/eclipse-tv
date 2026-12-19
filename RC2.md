# Eclipse RC2 · Performance test

Android TV and Google TV · 1.1.2-rc.2 · 1105 · tv.eclipse.preview.cinema

## Install

Open Eclipse-1105.apk and choose Update over RC1. If asked to uninstall, cancel to protect local data. No server is required for manual installation.

## Changes to try

- In Modern Home, move one card at a time, then hold left or right. The hero now waits 145 ms after a deliberate step and 260 ms after a rapid repeat. RC1 used 450 and 400 ms respectively. These are configured delays. Device response also depends on decoding, network and rendering.
- During a vertical scroll, the hero waits for scrolling to finish if necessary. Artwork prefetch uses the card dimensions and revision-zero key, and skips the redundant initial request for the first card. Pending horizontal prefetch waits briefly before queuing a neighboring card.
- Collections groups writes during repeated remote presses and flushes remaining positions on leaving. Covers use display-based decode requests up to the previous 440 × 660 target. On a 306-pixel card the requested size is 320 × 480. Actual image memory depends on the decoder.
- Low-memory TVs limit simultaneous image decoding and network requests. This can trade some initial loading speed for less contention.
- Automatic profile entry requests only the selected catalog background. Editing profiles still loads the available backgrounds. Profile themes no longer restart their observers on name or avatar changes alone.

## Test the RC1 updater

If using a configured test server, upload Eclipse-1105.apk and Eclipse-RC2-source.zip to its root, followed by the new beta.json. Retain the corresponding source for each build. Do not overwrite a newer feed. For a new server see RC1.md for the address setup, using the RC2 files instead of the RC1 files. The included stable.json is an empty placeholder for a new test server only. No remote files are changed by building this archive.

Keep RC1 on the test TV until the feed is ready. Choose Settings → About → Beta and Check for updates. Review the notes, download, then confirm the Android installation. After installing RC2, the same feed should report no newer update.

## Before publishing

Test cold start, profile switching including PINs, artwork after fast scrolling in both directions, progress after playback, returning from a collection and restart. Compare against RC1 on the same TV with the same profile and network. Check memory and frame times on device. Standalone Kotlin checks cover logic only.

Modified from Nuvio TV. See LICENSE and README-UPSTREAM.md. Run scripts/check-rc.sh with Kotlin/JVM and Python 3. The universal TV test build uses assembleFullDebug with debuggable=false and private signing credentials supplied outside the project.
