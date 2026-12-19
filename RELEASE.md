# Eclipse 1.0 • Build 1107

Eclipse 1.0 includes the cinematic Home screen, dedicated Xperience Collections, Quick controls, coordinated accents and RC3 navigation improvements. The update host is now built in. Existing Beta users keep their channel. New users start on Stable.

## Test the signed update

1. Extract Eclipse-1.0-R2.zip once. Leave the inner source ZIP intact.
2. In Cloudflare R2, open eclipse-updates → Objects. Upload Eclipse-1107.apk and Eclipse-1.0-source.zip at the bucket root. Leave RC3 files in place.
3. Check both public links from README.md. Compare the APK size and SHA-256 with beta.json.
4. Replace beta.json. On RC3 with Beta selected, check for updates and approve the update. Verify build 1107, saved profiles, playback, Collections and the next update check.
5. Only after testing, replace stable.json. Confirm the Stable feed reports 1107. Keep feed files uncached. For wider distribution move to a custom domain and keep older update addresses working during migration.

## Publish on GitHub

Create a public eclipse-tv repository. Extract Eclipse-1.0-source.zip and commit the contents of Eclipse, including hidden project files. Check the staged files before pushing. Keep signing keys, private properties and tokens outside the repository. Tag the reviewed commit v1.0.0 and create a release named Eclipse 1.0. Attach the signed Eclipse-1107.apk and matching Eclipse-1.0-source.zip. Include the APK SHA-256 from stable.json in the release notes. CI test builds use a different key and cannot replace the release APK.

For future updates increase the version code and package version. Keep the same signing key. Run scripts/make-feed.py with the signed versioned APK, channel and quoted release notes. Publish a new immutable filename for each APK and keep the source beside it.
