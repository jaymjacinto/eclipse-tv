# Eclipse RC1 · Android TV and Google TV

Build 1104 · 1.1.2-rc.1 · tv.eclipse.preview.cinema · December 19, 2026

## Install on your TV

Open Eclipse-1104.apk on the TV and select Update over RT4. Cancel if Android asks you to uninstall first. You can use Eclipse without setting up an update address. This is the first version that supports this feed, so install it manually.

## Optional Cloudflare setup for the owner

R2 stores the APK and two small files that tell Eclipse which version to offer. This setup makes the uploaded files public. Skip it for private testing. Keep your TMDB Worker separate. Never upload a signing key, passwords or account data. Check any billing prompts before enabling R2.

1. Open https://dash.cloudflare.com and go to Storage & databases → R2 Object Storage → Overview. Create an empty bucket for Eclipse releases only.
2. Open the bucket. Under Objects, choose Upload. Put Eclipse-1104.apk, Eclipse-RC1-source.zip and this RC1.md in the root. Upload beta.json and stable.json last. Extract the setup zip first. Do not upload the setup zip itself.
3. For testing, go to the bucket’s Settings → Public Development URL → Enable. Type allow and select Allow. Copy the HTTPS address ending in r2.dev. Anyone with the URL can access those objects. Use an R2 custom domain for production. Avoid caching the two JSON files.
4. Open that address with /beta.json added in a browser. Confirm versionCode is 1104. The APK must be accessible at /Eclipse-1104.apk on the same host without redirects or login.
5. On each TV open Eclipse → Settings → About → Eclipse update address. Enter just the HTTPS host with no path. Choose Save. Use the Beta channel and Check for updates. RC1 should report that it is current. Stable has no release yet. Saving an empty address disconnects the TV.
6. With notifications enabled Eclipse checks on app startup. A newer version offers release notes and a download. Android may ask you to allow installs from Eclipse before it shows the installation prompt. Confirm the update yourself.

## Future releases

Keep the same signing identity and package. Increment both the version code and semantic version. A possible next build is 1105 and 1.1.2-rc.2. Use the Android SDK build tools on PATH and run this in a staging directory.

    python3 make-feed.py Eclipse-1105.apk beta "Describe changes here"

Upload the corresponding source, APK and then the generated beta.json. For a stable release use a plain version like 1.1.2 and generate stable.json. Generate beta.json too if that channel should also see the stable release. Never change an existing signed APK in place. Retain the source alongside each download. The included CI workflow uses a disposable key, so its APK cannot update this build.

## TV checks before wider distribution

- Update from RT4. Check sign-in, profiles, each profile’s accent, addons, Xperience rows and progress.
- Use Search, Library and Settings with the remote. Play a movie and a series episode. Resume after restarting and check sync on a second device.
- Check a slow network and an offline startup. Confirm browsing still works if the feed is unavailable.
- Test the full upgrade to a newer signed APK on a spare TV, including cancel, retry, release notes and the Android confirmation screen.

## Source and references

Eclipse is a modified Nuvio TV project. The matching source for this release is Eclipse-RC1-source.zip, including LICENSE and upstream notices. Retain notices and review distribution rights and external service terms before public distribution. The test build uses the existing Eclipse TMDB relay. No new relay is required.

Cloudflare instructions are at https://developers.cloudflare.com/r2/buckets/public-buckets/ and https://developers.cloudflare.com/r2/objects/upload-objects/.
