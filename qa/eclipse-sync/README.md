# Eclipse Sync · 1.2.4

Use two TVs with the same Nuvio account and profile. Saving from a fresh installation can replace a real backup. Use a test profile for destructive tests.

## Try the receiving TV first

1. Leave the original installation and backup in place. Open Eclipse TV on the receiving TV and sign in with the same Nuvio account. Select the same profile.
2. Open Settings → Accounts → Eclipse Sync. The app checks the cloud on first sign-in and can restore a previously saved backup automatically. Opening the comparison does not upload. Choose Refresh to check again.
3. Compare the accent and background under This TV and Cloud Copy. The copy code identifies the saved revision. Both TVs on 1.2.4 should show the same code after Refresh. This TV is a random, local six-character label for this profile. A 1.2.3 copy may have no sender.
4. Choose Restore to this TV and confirm only if the cloud column contains the desired appearance. If it already matches, no further restore is needed. Leave Auto sync off while diagnosing a mismatch.
5. If the cloud column is wrong or missing, return to the original TV. Confirm the desired colors and profile there, include Colors & backgrounds and use Upload in 1.2.3 or Save to cloud in 1.2.4. On the receiving TV choose Refresh. Never save untouched beta defaults over a wanted copy.
6. After the TVs match, optionally enable Auto sync in both beta installations. While Eclipse is open it checks when resumed, shortly after local changes, and about every three minutes. Merge now checks immediately. The first merge favors existing cloud categories and saves missing ones. Later merges stop on competing edits to the same setting.

## Scope and diagnostics

- New saves preserve the existing eclipse_tv_2 settings format. Older eclipse_tv groups are read only for migration. The Nuvio tv record is never a target for these controls. Profile and account selections must match before and after network calls.
- A separate optional eclipse_tv_2_sender receipt contains a random sender label and a digest of the saved settings and server timestamp. It carries no hardware name, email or credentials. Missing or stale receipts do not block restoring. The Copy code is a comparison aid, not a sign-in or transfer code.
- A skipped category is left alone. A missing category has no backup. A saved empty category means defaults. The comparison counts saved keys, including overrides, tint and per-row options that are not shown in the short summaries. Matching per-row overrides require the same catalog identifiers.
- This is appearance sync. It does not copy passwords, subscriptions, add-ons or playback histories. Existing account sync remains separate.
- For a mismatch, note the profile number, copy code, the two color summaries and the status on each TV. Do not include account details or tokens.

## Engineering checks

From the source root set GRADLE_HOME to Gradle 8.13 and JAVA_HOME to a JDK 17 installation, then run `bash qa/eclipse-sync/run.sh`. The test harness compiles the real controller, rules and codecs against simulated storage, network and profile adapters. It needs no live credentials. For an Android preview build use the existing release prerequisites, supply the configured public integration IDs and relay, and run `./gradlew :app:assembleFullRelease -PeclipseUnsigned=true -PeclipseUiPreview=true -PuseLocalFfmpegDecoder=false`. Sign the preview separately. Keep the production signing key offline.
