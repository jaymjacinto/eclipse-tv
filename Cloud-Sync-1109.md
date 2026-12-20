# Eclipse 1.2.0 Beta 1 · build 1109

This private Android TV beta adds Eclipse Sync under Settings → Account for signed-in users. Install the APK over 1108. If Android requests an uninstall, cancel and check the package and signer.

## First sync

1. Start on the TV whose appearance you want to keep. Sign in to Nuvio and select a profile.
2. In Settings → Account → Eclipse Sync, review the selected categories. Choose Sync now. The first successful sync creates a cloud copy if none exists. If this account and profile already have a cloud copy, those choices take priority for each category on its first sync. Use Upload instead only to deliberately replace those cloud choices.
3. Wait for In sync and the confirmation time. On a second TV running this beta, use the same Nuvio account and profile. Choose Restore and confirm. Restore only retrieves categories that have a cloud copy.
4. Turn on Automatic on each TV and profile you want to keep synced. While the app is active it checks shortly after a change, when returning to the foreground, and about every three minutes. Use Sync now for an immediate check. Keep the panel open during a manual operation.

## Categories and privacy

- Colors and backgrounds include the Eclipse accent, palette preference and two gradients. Before selecting a profile, the picker uses the currently active profile.
- Home cards include row sizing, card shapes and the cinema option.
- Collections include layout, individual format and size overrides, and folder sort order. Sync your collections normally in Xperience first. Matching rows need matching identifiers.
- Navigation and motion include idle timing, ambient mode, navigation visibility, backdrop shade, corners, motion, intro animation and chime.
- The Eclipse record contains only validated appearance settings and hashed row identifiers. It excludes playback, hardware performance mode, add-on URLs, credentials, viewing history, selection positions and update configuration. The automatic switch and category selections are local. Turning a category off leaves existing cloud data intact.
- Prior Eclipse choices were partly device-wide. The first signed-in account after upgrading inherits the device's legacy settings for each profile. Subsequent accounts start separately. The original files remain on the TV.

## Recovery and beta limits

Changes to different settings can merge. If the same setting changed differently, select Restore to take the cloud copy or Upload to keep this TV's copy. These operations replace all selected categories, so deselect any you do not want to replace. A missing or unrecognized record, interrupted request or rejected server write never causes a fallback to the standard TV settings record. After an unconfirmed write, reconnect and try Sync now. Unknown versions are rejected.

This beta depends on the hosted Nuvio service allowing an independent eclipse_tv platform record, timestamp-guarded writes and reads. Local SQL tests use the public self-host code with simulated identities. Hosted compatibility and actual TV navigation require validation before public distribution.

## Two-TV test checklist

- Start with the first TV only. Set a distinct accent, Home size and mixed Collections rows. Sync, then restore on the second TV.
- Change different settings offline on both TVs and reconnect one at a time. Confirm both changes survive.
- Change the same accent differently while offline. Confirm the second sync reports a conflict and test Restore.
- Disable a category on TV two, change it on TV one, and verify that TV two retains its local preference.
- Switch profiles and accounts. Verify the accent and row sizes stay separate. Restart and check again.
- Confirm the regular Nuvio settings, sign-in, library and progress remain intact. Verify a failed network request keeps local choices.

## Beta distribution

Test privately first. For the beta feed, upload the signed APK and source archive at the bucket root before replacing beta.json. Keep the stable feed unchanged. The GitHub changes archive includes the 1108 Collections changes and the 1109 sync changes, relative to the 1107 source. Review any local edits before merging.
