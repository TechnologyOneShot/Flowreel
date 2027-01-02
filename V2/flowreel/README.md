# Flowreel

An original, from-scratch Android video-streaming client — Kotlin + Jetpack
Compose, Clean Architecture, Hilt, Retrofit, Room, Media3/ExoPlayer.

Flowreel is **not** a YouTube client, does not scrape YouTube, does not
extract or download YouTube-hosted media, and does not bypass DRM or
advertising on any third-party platform. It supports two conceptual media
sources — first-party/licensed content (fully controllable: background
playback, PiP, offline download, where the *backend* explicitly authorizes
it) and official third-party embeds (played back only through that
platform's own sanctioned mechanisms, with no assumed capabilities). See
`ARCHITECTURE.md` for how that boundary is enforced in code.

## Status: all seven phases built — only a small part has been compiled or tested

This repository is being built in the phased order below (mirroring the
product/engineering plan it was commissioned against). Phases 1–7 are complete; each phase adds a slice of real, working
functionality — nothing is a placeholder pretending to be a finished feature
(the screens still labeled as placeholders say so on screen).

| Phase | Scope | Status |
|---|---|---|
| 1 | Project setup, DI, network, database, domain models, design system, nav skeleton | ✅ Done |
| 2 | Home feed, Search, Watch screen, core player abstraction | ✅ Done |
| 3 | Mini-player, History, Watch Later, Playlists | ✅ Done |
| 4 | Media3 playback service, background playback, media notification, lock-screen controls | ✅ Done |
| 5 | Picture-in-Picture, downloads, offline playback | ✅ Done |
| 6 | Subscriptions, comments, profile, settings, notifications, sign-in | ✅ Done |
| 7 | Release engineering (wrapper, CI, R8, signing), network/auth fixes and tests, colour + semantics accessibility pass, analytics seam, performance config | ✅ Done — but see *Known gaps* for what "done" does not include |

## Known gaps

Things a reader might assume exist and don't — stated here so nothing is a surprise:

* **Explore** is still a labeled placeholder. The brief's navigation lists it,
  but no phase in the plan builds it.
* **History isn't synced** across devices, even signed in (the `/history`
  endpoints are in the contract but unused).
* **Comments**: no replies thread, no comment likes (no endpoints for either).
* **No new-upload push notifications** — that needs a push service; see
  `ARCHITECTURE.md` (Phase 6b) for what's missing and the way to add it.
* **No quality or caption picker** UI; no default-quality setting.
* **No DRM-protected downloads**, no offline captions (`DOWNLOADS.md`).
* **Test coverage is thin outside the network/auth layer.** No Compose UI tests, almost no
  ViewModel tests, nothing for `DownloadWorker` or the player, no Room migration tests
  (they need schema JSON that exists only after the first build). See `TESTING.md`.
* **No device verification of anything:** TalkBack behaviour, performance (nothing has been
  measured; there is no baseline profile), R8's effect at runtime, PiP, the foreground-service
  download notification on Android 14, warm-start deep links (`ACCESSIBILITY.md`, `PERFORMANCE.md`).
* **Demo mode's remote sample URLs were never verified** (no access to those hosts when written); the app checks them on the device and hides any that don't answer. Only the 3 bundled clips are guaranteed (`DEMO.md`).
* **No captions picker** — also the largest accessibility gap for deaf and hard-of-hearing users.
* **No analytics or crash-reporting vendor.** A seam exists; release builds send nothing.

## Verification status — please read

**The project has never been built end to end, and nothing has been run on a device by its author.**
`VERIFICATION_REPORT.md` (Phase 7C) has the evidence; in short:

* **Real Gradle 8.14.3 was run against the project.** It evaluated `settings.gradle.kts` (18 modules) and began
  the root build script, then stopped because the plugin repositories were unreachable from that environment.
  **No APK has been built.**
* **A subset was compiled and tested for real:** 56 pure-Kotlin files compiled with the actual Kotlin 2.2.21 compiler, and
  **142 of the project's 235 test methods ran under JUnit — all passed.** The other 93 (77 unit, 16 instrumented) need the
  Android toolchain or a device and have not run. Phase 7D's Android-side code (fullscreen, the Retry wiring, the interceptor,
  the download worker, Settings) was **reviewed line by line but never compiled** — see VERIFICATION_REPORT.md.
* **Structural checks pass:** every Kotlin file parses (tree-sitter); no file lacks a `package`; no project name is used
  but undefined (apart from a reviewed list of 121 external-library names); the other ~390 compiler errors from a
  library-less compile were each traced to an unresolved library type; **every Room `@Query` (45) and migration is valid
  in real SQLite and the migration-built tables match their entities**; the Hilt graph has no missing or duplicate
  binding (77 bindings, 145 dependencies — an approximation of Dagger, not Dagger); every `libs.` alias in the build scripts exists in the catalog, every manifest component with an intent-filter
  declares `android:exported`, and every resource reference resolves; all XML/YAML parses.
* **What this found:** `DownloadsUiState.kt` had been corrupted since Phase 5 — no `package` line, and the UI-state class
  and four functions the Downloads screen needs were missing — so `:feature:downloads` could not have compiled. Every
  earlier "review" missed it. It was rebuilt from its test and call sites; that reconstruction is itself unverified beyond its own test.
* **CI can produce the missing evidence:** pushed to GitHub, `.github/workflows/ci.yml` builds the debug APK and uploads it,
  runs the tests, lint and R8, and runs an emulator smoke test that uploads screenshots and logs. **That workflow has never run.**
* **Open content (new):** with no backend configured the app reads real videos from PeerTube and the Internet Archive, read-only (BACKEND.md section 0). It was written but **never run**; neither service could be reached from the build sandbox.
* **Quality option (new):** a quality menu on the player for streams that offer several qualities (PeerTube's adaptive streams); never run on a device.
* **Not verified at all:** playback of any video in the app (bundled or online), the player service, every on-device
  behaviour, the online sample URLs, lint, R8, CI. See the report's §7.

**A caution about earlier reviews.** Phases 1–7 were each described as "reviewed by reading", and each time a later
look found real defects in earlier code: every HTTP error would have crashed the app; concurrent 401s and a brief
offline period both signed the user out; the refresh call could deadlock; the Gradle wrapper, launcher icon and window
theme did not exist; a pinned dependency (KSP) did not exist; a screen's failed video was a black rectangle and its Retry
did nothing; and a source file was missing half its contents. Reading is not verification. Assume more such defects remain,
and treat the first real `./gradlew assembleDebug` as the first real test. `./scripts/verify_on_device.sh` runs the whole
verification on a machine that has the Android SDK and writes a report from real exit codes.

## Requirements

- Android Studio (current stable) with an SDK Platform for API 36 installed
- JDK 17
- No API keys or secrets are needed to *build* — or to *run*: with no real backend configured the app
  starts in **demo mode** (built-in sample content, a fake account; see `DEMO.md`). To use a real
  backend, implement the contract in `API.md` and pass `-Pflowreel.apiBaseUrl` / `-Pflowreel.oidcIssuerUrl`.

## Getting started

```bash
git clone <this-repo>
cd flowreel
cp local.properties.example local.properties   # then edit sdk.dir
./gradlew assembleDebug        # the Gradle wrapper (8.14.3) is in the repo
```

Then see `TESTING.md` for the test commands and `RELEASE.md` before shipping anything.

**It runs without a backend.** Until you point it at one, Flowreel is in demo mode: three bundled clips
that play with no network, plus public sample videos that are probed on the device before being listed.
See `DEMO.md` for what that does and does not promise.

## Module map

See `ARCHITECTURE.md` for the full explanation. Short version:

```
:app                    single Activity, navigation, DI wiring
:core:model             pure-Kotlin domain models (no Android dependency)
:core:common            dispatchers, NetworkMonitor, DataResult, AppLogger
:core:designsystem      Compose theme, spacing/shape/type/motion tokens
:core:database          Room entities + DAOs
:core:network           Retrofit service, DTOs, auth interceptors
:core:data              repository interfaces + implementations, mappers
:core:player            PlaybackManager abstraction + ExoPlayer implementation
:core:ui                shared Compose components (VideoCard, PlayerSurface, MiniPlayer, etc.)
:feature:home           Home feed (Paging 3, Continue Watching)
:feature:search         Search (debounced suggestions, recent searches, paged results)
:feature:watch          Watch screen (real ExoPlayer playback, like/save, related videos)
:feature:library        History, Watch Later, and Playlists
:core:download          DownloadWorker, safe file handling, plain download HTTP client
:feature:downloads      Downloads screen (progress, pause/resume, storage, Wi-Fi-only)
:feature:settings       Settings (theme, dynamic color, autoplay, Wi-Fi-only, clear history)
:feature:profile        Profile + OIDC sign-in (AppAuth, PKCE)
:feature:subscriptions  Following tab (latest + channels) and Creator pages
```

## Documentation

- `ARCHITECTURE.md` — module boundaries, dependency rules, key decisions and their rationale
- `DOWNLOADS.md` — the authorization model, storage decisions, states, and this phase's explicit limits
- `API.md` — the backend contract: endpoints, paging, errors, capability semantics, and what's an addition to the brief's list
- `PRIVACY.md` — what's stored, what's sent, what's not collected, and the controls and gaps
- `PLAYER.md` — the PlaybackManager abstraction, its Phase 2 ExoPlayer implementation, and the Phase 4 upgrade path to background playback
- `SECURITY.md` — what ships in the APK, the sign-in flow, token storage, backup rules, and the known gaps
- `TESTING.md` — what's tested, what isn't, and the static-check tooling
- `RELEASE.md` — configuration, signing, R8, app links, Play Console, pre-release checklist
- `ACCESSIBILITY.md` — the colour audit (tested), the semantics fixes (not), and the manual checklist
- `PERFORMANCE.md` — what's designed in, what was added, and what has never been measured
- `DEMO.md` — demo mode: the built-in sample content, how videos are checked, and its limits
- `BACKEND.md` — exactly what is needed to connect a real backend (no backend exists or has been tested), and how builds keep demo data out of production
- `scripts/README.md` — the verification scripts, their exit codes (2 = SKIPPED and 3 = PARTIAL are *not verified*), and how they find their tools

## License / brand notice

"Flowreel", its color palette, and its icon are original assets created for
this project. No YouTube trademarks, logos, or brand assets are used
anywhere in this codebase.
