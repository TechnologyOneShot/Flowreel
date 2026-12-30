# Security

The one rule underneath everything here: **the server is the authority; the
client only reflects it.** `downloadToDeviceAllowed`, `pipAllowed`,
`backgroundPlaybackAllowed` and friends are UI hints that make the app honest
about what it can do. They are never what *grants* anything — the backend
must enforce every one of them (Section 39/54/68).

## What ships in the APK

| Value | Public? | Where |
|---|---|---|
| API base URL | yes | `BuildConfig.API_BASE_URL` |
| OIDC issuer URL, client id, redirect URI | yes — by design | `BuildConfig.OIDC_*` |

An OAuth2 *public client* using PKCE has no client secret; the issuer, client
id and redirect URI are meant to be visible. **Never** put in the APK or
`BuildConfig`: signing keys, third-party API secrets, privileged backend
credentials, or anything that would let someone act as the server. All of
those stay server-side (Section 22/24). The `OIDC_*` values are placeholders
(`auth.flowreel.example.com`); sign-in cannot succeed until they point at a
real identity provider.

## Authentication (Section 32)

Sign-in is the OAuth2 **authorization-code flow with PKCE in a Custom Tab**,
via AppAuth (`OidcAuthenticator`, `:feature:profile`):

1. Discover the provider's endpoints from the issuer URL.
2. Open the provider's own login page. **The app never sees the password.**
3. AppAuth generates the PKCE verifier and carries it inside the request that
   returns in the result Intent — so the exchange still works if the process
   was killed while the user was in the browser.
4. Exchange the code for tokens; hand them to `AuthRepository`.

Anonymous use is a first-class mode: the home feed, search and playback all
work signed out. Sign-in unlocks account-synced features only.

**Session lifecycle.** The access token is short-lived. On a `401`, `TokenAuthenticator`
refreshes once and retries once — and the details matter, because Phase 1–6 got them wrong:

* **One refresh at a time.** Several requests usually fail together. Refresh tokens are
  typically single-use, so if each refreshed on its own the first would win and the rest
  would be refused and sign the user out of a good session. A lock serialises them, and a
  request that waited reuses the refresh that already happened.
* **Rejected ≠ unavailable.** Only a refresh the server *rejected* (400/401/403) clears the
  session. Being offline, a timeout, a 429 or a 5xx leaves it alone and fails the request as
  a network error. (They used to be the same `null`, so a lift ride signed you out.)
* **The refresh uses its own OkHttp client** (separate dispatcher, no auth interceptor, no
  authenticator). Sharing the main one would let a 401 on the refresh recurse, and — because
  OkHttp allows only 5 concurrent requests per host — five requests parked in the
  authenticator could starve the very refresh they are waiting for.
* **`ApiException` is an `IOException`.** OkHttp tolerates only IOExceptions escaping an
  interceptor; anything else is re-thrown on its dispatcher thread, which on Android kills
  the process. As a plain `Exception` it crashed the app on every non-2xx response.
  `ApiErrorHandlingTest` guards this.

When a session does end, every screen observing `AuthRepository` flips to signed-out on its
own (Flow G). A sign-in whose response has no refresh token is rejected — such a session
would silently die when the access token expired.

> **Contract assumption you must confirm.** Initial sign-in talks to the OIDC
> provider; *refresh* talks to this app's backend (`POST /auth/refresh`,
> JSON). That is only coherent if the Flowreel backend **is** the
> authorization server (or fronts it) and accepts the refresh tokens it
> issued. With a third-party identity provider, refresh must go to that
> provider's token endpoint instead, which means changing
> `AuthTokenStore.refreshAccessToken`.

## Token storage

* Tokens live **only** in `AuthTokenStore`, backed by
  `EncryptedSharedPreferences` (AES-256-GCM values / AES-256-SIV keys, master
  key in the Android Keystore). Settings live in a *separate*, plain DataStore
  — nothing sensitive is ever written there.
* No other class reads a refresh token; `AuthTokenProvider` exposes only the
  access token and "please refresh".
* **Excluded from backup.** `backup_rules.xml` and `data_extraction_rules.xml`
  exclude shared preferences and downloads. The Keystore key can never move to
  another device, so restoring the encrypted file there would leave it
  unreadable; a restored install should simply start signed out. (Found while
  writing this document: the manifest previously had `allowBackup="true"`
  with no rules.)
* **Caveat:** `androidx.security:security-crypto` has been alpha upstream for
  years. Pin and vet the exact version you ship, or migrate to Tink / a
  Keystore-backed DataStore, before release.

## Nothing leaks into logs (Section 44)

* `AppLogger`'s release binding is a no-op; nothing calls `android.util.Log`.
* `HttpLoggingInterceptor` is `BASIC` in debug (method, URL, status — no
  headers, no bodies) and `NONE` in release.
* `OidcTokens.toString()` is redacted, so an accidental `log("$tokens")`
  prints nothing useful.
* Notification text carries only title/creator, never a URL or credential.

## Network

* Cleartext HTTP is refused app-wide (`network_security_config.xml`), including
  for downloads, so a non-`https` signed URL fails rather than downloading.
  **Debug builds only** (`app/src/debug/res/xml/`) additionally allow plain HTTP to `10.0.2.2` /
  `localhost` (a backend on your dev machine) and trust user-installed CAs (a debugging proxy).
  That file lives in the debug source set, so it cannot reach a release build.
* Server responses are validated: non-2xx becomes a typed `ApiException`; DTOs
  ignore unknown keys but *require* the capability block (a response without
  it fails to parse instead of defaulting to "everything allowed").
* **Downloads use a separate, interceptor-free HTTP client.** The signed URL
  is pre-authorized by its own parameters; attaching the app's bearer token
  would leak the session to a CDN. See `DOWNLOADS.md`.

## Files and input

* Download filenames are derived from the video's own title/creator and
  sanitized (path traversal, reserved characters, length); the server's raw
  filename is ignored.
* Downloaded files sit in app-private storage: no storage permission, invisible
  to other apps, deleted on uninstall, checksum-verified on arrival.

## Build and release hygiene

* Signing keys come from a git-ignored `keystore.properties` or environment variables, never a
  committed file. A release build **refuses to run against the placeholder endpoints**.
* `android:debuggable` is off for release; StrictMode and LeakCanary exist only in debug.
* CI validates the Gradle wrapper jar before running it and runs with read-only repo permissions.
  Still to do (see `RELEASE.md`): pin the wrapper's SHA-256, commit Gradle dependency-verification
  metadata, and pin GitHub Actions to commit SHAs rather than major-version tags.
* The version catalog's GitHub-hosted versions are checked to exist (`scripts/verify_versions.py`);
  one pinned version (KSP) did not, which would have failed the first build.

## Demo mode is not a security boundary

With no backend configured the app answers its own API calls in-process (`DemoBackendInterceptor`).
In that mode **any bearer token counts as signed in** and the "account" is fake. Two guards keep this
out of production: a release build **refuses to build** while demo mode is on or an endpoint is still
the `example.com` placeholder, and a visible banner marks every demo session.

## Known gaps — not claimed as done

* **No certificate pinning.** A deliberate trade-off (pinning breaks on
  certificate rotation without a careful rollout plan); add it if your threat
  model needs it.
* **No root/tamper detection, no `FLAG_SECURE`** on the player. DRM-protected
  playback still relies on the platform's Widevine level.
* **No analytics or crash-reporting vendor.** A vendor-neutral seam exists
  (`Analytics`, `CrashReporter`); release binds no-ops, so nothing is sent.
  Adding a vendor means updating `PRIVACY.md` in the same change.
* **Backend responsibilities that cannot be enforced from here:** per-user
  rate limiting and abuse protection, comment length and content moderation
  (the app's 500-character cap is convenience, not enforcement), short signed-URL expiry, revocable
  downloads, region/entitlement checks, and refusing to issue stream URLs the
  user isn't entitled to.
* None of this has been penetration-tested, and none of the code has been
  compiled or run (see the README's verification note).
