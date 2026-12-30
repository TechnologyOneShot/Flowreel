# Releasing

Nothing here has been run — there has never been a successful build. Treat the
first release as the second thing you do, after getting a green CI run.

## One-time setup

1. **Wrapper checksum.** `gradle/wrapper/gradle-wrapper.properties` has no
   `distributionSha256Sum` (a checksum recited from memory that's wrong fails every
   build). Add the one for 8.14.3 from <https://gradle.org/release-checksums/>.
2. **Dependency verification.** `./gradlew --write-verification-metadata sha256 help`
   writes `gradle/verification-metadata.xml`; commit it so a tampered artifact fails the build.
3. **Commit the Room schemas.** After the first build, `core/database/schemas/` exists
   and is untracked; CI fails until it's committed.
4. **Check the unverified versions.** `python3 scripts/verify_versions.py` covers what's on
   GitHub. AndroidX, AGP and `security-crypto` are Google-Maven-only: check them in Android
   Studio. `security-crypto` has been alpha for years — see `SECURITY.md`.

## Configuration (never committed)

| Value | How |
|---|---|
| API / OIDC endpoints | `-Pflowreel.apiBaseUrl=… -Pflowreel.oidcIssuerUrl=… -Pflowreel.oidcClientId=…` |
| Version | `-Pflowreel.versionName=1.0.0 -Pflowreel.versionCode=100` (CI: use the run number) |
| Signing | `keystore.properties` (git-ignored: `storeFile`, `storePassword`, `keyAlias`, `keyPassword`) **or** `FLOWREEL_KEYSTORE_PATH`, `FLOWREEL_KEYSTORE_PASSWORD`, `FLOWREEL_KEY_ALIAS`, `FLOWREEL_KEY_PASSWORD` |

A release build **refuses to run against the `example.com` placeholder endpoints**
(`verifyReleaseConfig`); CI's R8 check passes `-Pflowreel.allowPlaceholderUrls=true`
because it only cares that the minified build succeeds. With no keystore the release
is simply unsigned.

```bash
./gradlew :app:bundleRelease \
  -Pflowreel.apiBaseUrl=https://api.example.org/v1/ \
  -Pflowreel.oidcIssuerUrl=https://auth.example.org/ \
  -Pflowreel.versionName=1.0.0 -Pflowreel.versionCode=100
```

Use Play App Signing: upload an AAB, keep the upload key offline.

## R8 / minification

`app/proguard-rules.pro` is deliberately short and relies on libraries' consumer rules
(Retrofit, kotlinx.serialization, Room, Hilt, Media3, WorkManager). **That reliance is a
claim, not a fact.** CI proves only that the minified build *assembles*; whether it *runs*
is a device question. Smoke-test the release build: sign in, browse, play, background
play, download, comment. A `ClassNotFoundException`/`NoSuchMethodError` there means a
missing keep rule.

Upload `app/build/outputs/mapping/release/mapping.txt` with every release or crash
traces are unreadable (the rules keep file names and line numbers for exactly this).

## HTTPS app links

The manifest has an `autoVerify` intent filter for `https://flowreel.example.com/video/…`.
It only takes effect once that host serves
`/.well-known/assetlinks.json` containing your **release** certificate's SHA-256:

```json
[{ "relation": ["delegate_permission/common.handle_all_urls"],
   "target": { "namespace": "android_app", "package_name": "com.flowreel.app",
               "sha256_cert_fingerprints": ["<SHA-256 of the Play App Signing certificate>"] } }]
```
Use the *App signing* certificate shown in Play Console, not your upload key. Change the
host in the manifest and in `FlowreelNavHost`'s `navDeepLink` together.

## Play Console

* **Data safety form**: derive it from `PRIVACY.md`. No analytics or ads SDK is bundled.
* **Permissions**: `POST_NOTIFICATIONS` (download progress/results, playback controls),
  `FOREGROUND_SERVICE_MEDIA_PLAYBACK` (background play), `FOREGROUND_SERVICE_DATA_SYNC` (downloads).
  Android 14+ requires a declaration for each foreground-service type.
* **Content**: this app plays what *your* backend serves; ratings and policy compliance
  depend on that content, not on this code.

## Before every release

- [ ] CI green: static checks, unit tests, lint, debug + release assemble, Room tests
- [ ] `core/database/schemas/` committed and up to date; a migration test for any schema change
- [ ] Release build smoke-tested on a device (see R8 above)
- [ ] Manual matrix: API 24, 29, 33, 34 and the newest — PiP, background play, notification
      and lock-screen controls, downloads (resume after airplane mode), deep links
      (cold *and* warm start), sign-in/out, notifications permission denied
- [ ] TalkBack pass and 200 % font scale (`ACCESSIBILITY.md`)
- [ ] `PRIVACY.md` still matches what the build sends
- [ ] `mapping.txt` archived
