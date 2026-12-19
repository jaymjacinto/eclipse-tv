# Eclipse RC3 · Release test

Build 1106 · 1.1.2-rc.3 · Android TV and Google TV

RC3 keeps RC2's navigation timings. The intro uses the saved motion setting and adds no startup timer. Alternate launcher artwork now matches the Eclipse icon picker. Home can fall back to another image for the focused title after a failed load. Collections retries initial focus for up to three frames. About shows the version, build and update setup state.

## Choose how to install

**Manual** — open Eclipse-1106.apk on the TV and choose Update. Cancel if Android asks to uninstall. No Cloudflare setup is required.

**Test the updater** — leave RC2 installed until you finish the steps below. Installing RC3 first means you will see “up to date” when testing this feed.

## Set up an R2 test bucket

The public development URL exposes the files to anyone with their addresses. Use this only if you want to distribute the test files publicly. Do not put keys, passwords, private media or account information in the bucket. The Eclipse metadata Worker is a different service. Leave it unchanged.

1. On your computer, extract Eclipse-RC3-Cloudflare.zip. Open the Upload folder. Keep the APK and source ZIP intact.
2. Sign in at https://dash.cloudflare.com/ and select your account. Open Storage & databases → R2 Object Storage → Overview. Review any subscription or billing prompt before accepting. Create a new bucket named eclipse-updates and use the default location.
3. In the new bucket, open Objects and choose Upload. Select the FILES inside Upload. Put them at the top level, without a folder or prefix. The root must contain Eclipse-1106.apk, Eclipse-RC3-source.zip, stable.json and beta.json. For future updates publish the new APK and matching source before replacing beta.json. Never replace a working stable feed with this empty stable.json.
4. Check that the bucket contains only the intended files. If you accept public access, open bucket Settings → Public Development URL → Enable. Type allow and choose Allow. Copy the resulting HTTPS address ending in r2.dev. For production use a custom domain and do not cache the feed files.
5. In a private browser window open that address with /beta.json appended. It should contain versionCode 1106. Try /Eclipse-1106.apk on the same host to verify that it downloads. No account sign-in or redirect should be required.
6. On RC2, open Settings → About. Choose Beta under Update channel. Under Eclipse update address, enter just the public address, such as https://pub-EXAMPLE.r2.dev with your actual subdomain. Omit /beta.json. Save and choose Check for updates if necessary.
7. Review the RC3 notes, download and confirm the Android installation. If prompted, allow Eclipse to install apps. Reopen About and verify build 1106. A second check should find no newer release.

## Troubleshooting

- If you see an access error, check public access and exact filename capitalization. An HTML login page is not an update feed.
- If no update appears, check that you selected Beta and still have RC2 (1105) installed. Stable is empty for this test.
- If verification fails, use the matching APK and beta.json from the same kit. Keep your installed app and data intact.
- Disconnect the TV by clearing its update address. Disable the public development URL in R2 to stop public access through that address.

## Device checks

Verify PIN and normal profiles, all launcher choices, Home artwork, fast scrolling, opening Collections after switching profiles, a movie, a series episode, subtitles, resume and account sync. An actual Android install and playback need a device.

## Project

Eclipse is a modified Nuvio TV project. Matching source, build files and upstream license are in Eclipse-RC3-source.zip. Build using assembleFullDebug with debuggable=false, the configured metadata relay and your own signing environment. Run scripts/check-rc.sh with Kotlin/JVM and Python 3. Never distribute your signing credentials.

Cloudflare documentation
- https://developers.cloudflare.com/r2/buckets/create-buckets/
- https://developers.cloudflare.com/r2/objects/upload-objects/
- https://developers.cloudflare.com/r2/buckets/public-buckets/
