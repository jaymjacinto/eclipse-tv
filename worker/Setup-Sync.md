# Sign-in recovery for Eclipse TV 1.3.1, build 1156

## Recovery service correction for Sports Hub Preview 26

If an existing deployment returns `eclipse-source-v1` but rejects new backups with HTTP 403, check the authenticated lookup inside `sourceKey`. On compatibility dates without `fetch_redirect_error`, Cloudflare rejects the old redirect option before calling the identity provider. The catch block maps that exception to 403. The anonymous health probe skips this code. A 403 can also indicate an actual account mismatch or an invalid envelope.

In **Workers & Pages → eclipse-tmdb → Edit code**, locate the fetch of `https://api.nuvio.tv/auth/v1/user` inside `sourceKey`. Change only `redirect:'error'` to `redirect:'manual'` and retain the existing `if(!result.ok)` rejection. A redirect response then fails the sign-in check without forwarding the session to another location. Preserve the current deployment version for rollback, all secrets, the compatibility date, bindings and other routes. If the live code differs, compare it before deploying. Never rotate `ECLIPSE_SYNC_SECRET` to address this error.

Run the following from the repository root with Node 24 and Cloudflare's `workerd` installed. The runtime fixture routes every subrequest to a synthetic identity service. The two Node checks alone do not exercise the runtime's request validation.

```sh
node worker/check.mjs
node worker/check-sync.mjs
workerd test worker/test/sync-runtime.capnp
```

After deploying, check the active version, the public health routes, and an authenticated recovery in the installed app. A healthy public route alone cannot confirm that the fix is live. On an installation with the complete list, use **Check now**. If the pairing error returns, review **Repair from this TV**. Approving **Use this TV’s list** replaces the account list for every profile after a safety copy verifies. Confirm **Ready for sign-in** and test the same account on a second installation before removing anything.

## One-time owner setup

This is an operator task. Viewers only sign in to their existing official account. Keep the app in testing until a second TV restores the test setup while the first TV is powered off.

1. In Cloudflare Workers & Pages open the existing **eclipse-tmdb** Worker for **jaymjmedia**. Save the current deployment and compare the live metadata routes with the included Eclipse-Worker.js. Preserve any newer changes. The added code is the sourceKey function and its helpers, plus the one route before the GET check. Keep the existing TMDB_API_KEY secret.
2. Generate a separate random 32-byte key once on a trusted computer. In Windows PowerShell use the snippet below. It puts a 64-character hexadecimal value on the clipboard. Save it privately in a password manager. Avoid shared clipboard sync. Never use a provider password, the APK signing key or the TMDB token here.
3. Under Settings → Variables and Secrets add a **Secret** named ECLIPSE_SYNC_SECRET with that value. Keep this same secret across deployments. Replacing or losing it blocks new sign-in recoveries of previously protected keys. Clear the clipboard after pasting. Keep request and response body logging and authorization header logging disabled.
4. In Edit code, deploy the merged module. Check [the recovery route](https://eclipse-tmdb.jaymjmedia.workers.dev/eclipse/live/v1) for exactly `eclipse-source-v1`. Check [metadata health](https://eclipse-tmdb.jaymjmedia.workers.dev/health) separately. A successful probe checks configuration alone. It cannot verify a sign-in or an account write.
5. Confirm that the official account service accepts the separate settings namespace, the session lookup and guarded updates using the two-device test below. Document automatic account sharing and the operator trust model for users before distribution.

```powershell
$bytes = New-Object byte[] 32
$rng = [System.Security.Cryptography.RandomNumberGenerator]::Create()
try { $rng.GetBytes($bytes) } finally { $rng.Dispose() }
Set-Clipboard -Value ([System.BitConverter]::ToString($bytes).Replace("-", "").ToLowerInvariant())
[Array]::Clear($bytes, 0, $bytes.Length)
```

Clear the clipboard after saving and pasting with `Set-Clipboard -Value "cleared"`. See [Cloudflare Worker secrets](https://developers.cloudflare.com/workers/configuration/secrets/).

## Privacy and data flow

The signed-in account shares its provider names, URLs, Xtream credentials, custom user agents, M3U and XMLTV sources across profiles. Removing a source changes the account copy. Local profile favorites and viewing history are independent. Guide data and channel lists are fetched on the TV. Guest sources stay local.

A TV generates a random source key. It encrypts the list locally using AES-GCM with the account as associated data. The account service stores the encrypted data in eclipse_tv_sources_1, slot 1. The Worker handles only key recovery. It sees an official bearer token, the public API key, account ID and source key or sealed key. It checks the session with the fixed official auth endpoint on each operation. The Worker binds its AES-GCM envelope to the verified account ID, with a fresh IV. The TV stores the envelope alongside the encrypted list. The Worker has no separate storage binding. The operator could technically access keys and account data. Treat this as server-assisted recovery. Anyone with the account can load and edit sources.

If the Worker is unavailable before the first envelope is saved, an automatic key exchange uses the authenticated account record. A new TV sends a public key. A TV with the sources must open Eclipse once to reply. The reply expires after seven days. Once an envelope exists, a recovery failure on a fresh TV waits for the service to recover. Existing TVs can continue using their local copies. Guest and self-hosted sessions never send keys to the Worker.

## Test before publishing

- Run `node check.mjs` and `node check-sync.mjs` with Node 24 from this folder. The identity provider is simulated.
- On TV A use a dedicated test account and nonproduction providers. Check Settings → Live TV → Eclipse Sync for Connected. Confirm all profiles see the sources. Power TV A off.
- Sign in on a fresh TV B with the same account. Confirm automatic restore, guide download and playback. Try changing a custom user agent and removing a test guide. Reopen A and check that the change arrives without duplicate rows.
- Check that a different account and guest see none of A's sources. Test offline navigation and recovery. Test existing profiles, an intentional Show Live TV off preference, a prior manual-link setup and two simultaneous edits.
- If the Worker fails, roll back its code while retaining the secret. Keep the existing TVs and app data until recovery has been verified again. Do not share a real session token or provider password in logs or screenshots.
