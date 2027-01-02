# Flowreel — Phase 7D verification report

**Read this first.** Phase 7D's code changes are done and its pure logic is tested under real JUnit, but **nothing in this
phase has been built with Gradle, run on a device, or installed as an APK** — the sandbox has no Android SDK and cannot reach
Maven. The acceptance criteria that need those (real build, APK, playback, CI, Room schema files) are **NOT MET**, and this
report says so item by item. No APK, no Gradle log, no lint report and no screenshot exists, and none has been faked.

Status words used below:

* **VERIFIED (JVM)** — the logic was executed by real JUnit on the real Kotlin compiler, and the test was shown to fail against the bug.
* **IMPLEMENTED, NOT VERIFIED** — code was written and reviewed line by line, but never compiled or run (it needs the Android toolchain).
* **NOT DONE** — could not be done in this environment.

---

## 1. Status of every Phase 7D requirement

| § | Requirement | Status | Evidence / what is missing |
|---|---|---|---|
| 7D.1 | Watch Retry bug | **Logic VERIFIED (JVM); UI wiring IMPLEMENTED, NOT VERIFIED** | Retry was wired to `onBackClick`. Now `WatchViewModel.retryLoad()` → `VideoLoadController`. 9 JVM tests record real state transitions: initial failure, retry after recovery, retry for a missing video (shows the *new* error), 10 rapid taps → exactly 1 request, retry ignored unless in Error, independent of another screen, cancellation. Never compiled in the Watch screen/ViewModel; real navigation ("retry after returning from a related video") not exercised — modelled as two independent controllers. |
| 7D.2 | Real fullscreen | **State logic VERIFIED (4 tests); everything visible IMPLEMENTED, NOT VERIFIED** | Same `PlayerSurface` laid out over the whole window (one player, one `PlayerView`); `FullscreenModel` in the ViewModel survives rotation; `BackHandler` exits fullscreen first; system bars hidden and always restored. **Not verified:** the button, Back, rotation, seek/pause while fullscreen, position preserved, portrait/landscape — all need a device. |
| 7D.3 | Room schema + migrations | **PARTIAL — schema JSON NOT DONE** | Done: test APK can now read `schemas/` (androidTest asset root); CI no longer fails on a fresh checkout (warns, uploads the generated files as the `room-schemas` artifact) but still fails on drift once committed; `FlowreelDatabaseCreationTest` (4) and `FlowreelMigrationTest` (4: 1→2, 2→3, 1→3, migration list) written; static SQL checks (below). **Not done:** generating `1.json`/`2.json`/`3.json` — only the real Room processor may write them (never by hand) and it cannot run here; versions 1 and 2 can only come from building the source at those versions, which this repository has no history for. Migration tests will report **SKIPPED** (not passed) until the JSON is committed. Neither instrumented class has run. |
| 7D.4 | PiP lifecycle fix | **Logic VERIFIED (JVM); wiring IMPLEMENTED, NOT VERIFIED** | A popped screen's late `onCleared()` used to switch PiP off for the screen beneath. `PipSupport.claim/release` is now ownership-checked; the screen claims on resume and releases on pause. 12 JVM tests including the exact A→B→A / late-clear ordering and 50-screen rapid navigation. Real PiP never run. |
| 7D.5 | Demo network & connectivity | **Pure logic VERIFIED (20 tests); OkHttp parts IMPLEMENTED, NOT VERIFIED** | Reachable and Range-capable are separate facts; probes run in the background with a bounded first wait (~1.5 s); unreachable remote samples are never listed (no more "fail open"); 206 needs a valid `Content-Range`, 200 means "ignores Range"; timeouts 3/3/5 s; cache 10 min / 45 s with expiry; no repeat probes; a probe that throws never reaches the feed; playback and downloads re-validate at that moment (a removed file → honest 503). Written but **not executed**: `HttpDemoProbeTest` (9, real wire: 206/200/404/HTML/timeout/DNS/closed port) and 5 net-new `DemoBackendTest` tests — they need OkHttp/MockWebServer. Airplane mode, slow network: device only. |
| 7D.6 | Downloads audit | **VERIFIED (JVM) for the pure rules; screen/ViewModel/worker NOT compiled** | 4 defects fixed (§2). 22 JVM tests (`DownloadSizesTest` 7, `DownloadsUiStateEdgeCaseTest` 15) cover 0 %, partial, 100 %, failed, expired, paused, the "file vanished → FAILED → retryable" state, delete rules, invalid/extreme progress, byte formatting and expiry boundaries. The original `DownloadsUiStateTest` was **not modified**. Caveat: the original file was lost in Phase 5; its intended behaviour is inferred from tests/docs/call sites. |
| 7D.7 | Verification scripts | **VERIFIED (on Linux)** | No hard-coded `/opt/kotlinc`, `/usr/…` or fixed `PATH`; compiler and jars found via flag/env/PATH/common dirs; one exit-code protocol (0 PASS, 1 FAIL, **2 SKIPPED**, 3 PARTIAL) — a skipped or partial check can never print PASS; pinned `scripts/requirements.txt` (versions actually installed); self-tests for all 10 scripts that can have one (all pass); `.gitignore` covers `__pycache__/`, `*.pyc`, `scripts/.venv/`; the ZIP contains none. **Untested on Windows and macOS.** |
| 7D.8 | Real backend & demo safety | **Logic VERIFIED (JVM, 16 tests + parity check); Gradle script NOT executed** | Fixed a real bug: demo mode was switched on by `apiBaseUrl.contains("example.com")` — a substring — so a real host like `api.myexample.company` would silently get fake data. Now decided by *host*. Malformed `-Pflowreel.demo=yes` used to be ignored silently; now the build fails. URLs/client id validated at build time and again at startup. Settings shows the backend and says demo likes/follows/comments/playlists are simulated and **not saved on any server**. `BACKEND.md` documents exactly what a real backend must provide. The Gradle copy of the rules was lifted out, compiled with the real compiler and agrees with `BackendConfig` on 33 URLs; the rest of `app/build.gradle.kts` (task wiring, `findProperty`) has **never run in Gradle**. No backend, production URL or OIDC credential was invented. |
| 7D.9 | Regression testing | **PARTIAL** | See §3. 142 of 235 methods executed and passed. **The target — all 130 previous methods executed — is NOT met: 59 ran, 71 did not.** A regression test was added for every confirmed bug that has an executable test, and each was shown to fail against its bug (§2). |
| 7D.10 | Complete Android build | **NOT VERIFIED — the first attempt failed** | The first real build attempt (on GitHub Actions) failed while configuring the project: the catalog had Hilt 2.60, whose Gradle plugin needs AGP 9, and the project uses AGP 8.13.2. Fixed in this ZIP (Hilt 2.58, the last release for AGP 8) and now guarded by `build_config_check.py`. **The second attempt failed too**: `app/build.gradle.kts` used `java.net.URI` / `java.util.Properties`, but in a Gradle Kotlin-DSL script `java` is Gradle's `java` extension, so they do not resolve (two uses were mine, two from Phase 7). Fixed with imports and now guarded by `build_config_check.py`; `config_parity_check.py` could not see it because it compiles the lifted code as ordinary Kotlin. **The third attempt failed too**, now in dependency resolution: `androidx.core:core-splashscreen:1.1.0` does not exist on Google Maven (the catalog's own header had marked the micro-libraries as unverified). Set to 1.0.1. That attempt also showed that every other library on `:app`'s runtime classpath resolved. **The fourth attempt failed too**, in `:app:checkDebugAarMetadata`: `androidx.hilt:hilt-navigation-compose:1.4.0` (and `hilt-lifecycle-viewmodel-compose`) and the Compose artifacts of `androidx.lifecycle:2.11.0` require AGP 9.1 and compileSdk 37, while the project is on AGP 8.13.2 / compileSdk 36. Those two versions were set one step back (Lifecycle 2.10.0, androidx-Hilt 1.2.0 — chosen from memory, not verified against Google Maven). The check passed every other library on the debug classpath. Moving to AGP 9.1 instead is a larger migration that was not attempted. **The fifth attempt got furthest: the Kotlin compiler ran on real project code for the first time and found one real error** — `LoadingSkeleton.kt` used `val alpha by transition.animateFloat(...)` without `import androidx.compose.runtime.getValue`. It was the only such file in the project (now checked by `static_checks.py`). `gradle.properties` now also sets `org.gradle.continue=true` (confirmed against Gradle's own source and docs) so one build reports every failing module, not only the first. **The sixth attempt found the next real Kotlin error**: `PlayerMappers.kt` (and its test) used `PlaybackException.ERROR_CODE_DRM_UNSUPPORTED_SCHEME`, which does not exist — Media3 calls it `ERROR_CODE_DRM_SCHEME_UNSUPPORTED`. `verify_apis.py` now checks every Media3 constant the project references against Media3's own source at the pinned version (17 found, 0 missing). Because the build now continues after a failure, the modules that do not depend on `:core:player` were compiled in that run without a Kotlin error; the modules that do depend on it have still not been compiled. **The seventh attempt compiled every library module and failed only inside `:app`** — three Kotlin errors: `FlowreelApplication.kt` called Coil 3's `crossfade(...)` without `import coil3.request.crossfade` (the import was confirmed in Coil's source), and `FlowreelBottomBar.kt` / `FlowreelNavHost.kt` used `currentBackStackEntryAsState()` as a delegate without the `getValue` import (`static_checks.py` now catches any `*AsState` delegate, and the Coil import). Every later stage (the rest of the `:app` build, packaging, the unit tests) is still untried, so more failures are likely. Until a build succeeds: no clean build, debug APK, unit tests via Gradle, lint, Room/KSP, Hilt/Dagger, R8, emulator install or smoke test. |
| 7D.11 | Device testing | **NOT VERIFIED — all 20 items** | App launch, Home feed, bundled videos, audio, controls, seek, Retry, fullscreen, background/notification/lock-screen/PiP, online samples, airplane mode, search, related, comments/likes, follow/playlists, downloads, themes, fonts, rotation: none run. |
| 7D.12 | Deliverables | see §6 | |

---

## 2. Bugs fixed (confirmed by reading the code), and why each is believed fixed

| # | Where | Bug | Fix | Regression test |
|---|---|---|---|---|
| 1 | Watch screen | Error **Retry navigated back** (`onRetry = onBackClick`) — nothing was retried | `retryLoad()` re-fetches the same video; accepted only from Error; single-flight | `VideoLoadControllerTest` ×9 |
| 2 | `PipSupport` / `WatchViewModel` | A popped screen's late `onCleared()` switched PiP **off for the screen beneath it** | Ownership-checked `claim`/`release` | `PipSupportTest` ×12 |
| 3 | Demo feed | Offline, the feed **listed every remote sample as playable** ("fail open") | Bundled always; remote only after a probe answered | `DemoProbingTest`, `DemoBackendTest` |
| 4 | Demo feed | First feed **blocked up to ~8 s** on probes | Background probes, ~1.5 s bounded wait | `DemoProbingTest` (bounded wait, dedupe) |
| 5 | Demo probe | "Reachable" and "supports Range" were one boolean; **a 200 counted as seekable** | Separate `ProbeResult`; 206 + valid `Content-Range` required | `DemoProbingTest` ×9 evaluator cases |
| 6 | Demo playback | A file removed after the probe was **handed to the player as a dead URL** | Playback re-validates; honest 503 | `DemoProbingTest`, `DemoBackendTest` |
| 7 | `formatBytes` | 1,048,575 B printed **"1024.0 KB"** | Round first, then promote the unit | `DownloadsUiStateEdgeCaseTest` |
| 8 | `DownloadWorker` | Unknown content length (OkHttp `-1`) recorded a total of **−1** (row read "0 B"), or **offset−1** on resume (false ~100 % bar) | `DownloadSizes.expectedTotal/finalTotal` | `DownloadSizesTest` ×7 |
| 9 | `formatExpiry` | `expiresAt − now` could **overflow** for a far-past expiry | Early `Expired` return | `DownloadsUiStateEdgeCaseTest` |
| 10 | `DownloadRepositoryImpl.pause` | Pausing a download that had just finished **overwrote COMPLETED with PAUSED** | Only QUEUED/DOWNLOADING can be paused | *(needs Room/WorkManager — no executable test)* |
| 11 | `DownloadWorker` | Without a checksum, a stream ending short of its announced length was **marked COMPLETED** | `endedEarly` → failed attempt, retried | `DownloadSizesTest` (the rule; the worker call is untested) |
| 12 | `app/build.gradle.kts` | **Substring** placeholder test could silently enable demo data (and `api.example.org` wasn't treated as a placeholder) | Host-based rules, shared with the app | `BackendConfigTest` ×16, `config_parity_check.py` |
| 13 | `app/build.gradle.kts` | Malformed boolean flags **ignored silently**; no URL validation | Strict flags; validation at build and at startup | `BackendConfigTest` |
| 14 | Room / CI | Test APK could not read exported schemas; **CI failed on a fresh checkout** | androidTest asset root; bootstrap-safe CI step | `build_config_check.py` (wiring) |
| 15 | Scripts | Hard-coded paths; skipped work reported silently; `verify_versions.py` said **MISSING when the network was down**; the harness **under-counted** inline `@Test` and listed nothing it skipped | `_toolchain.py`, exit-code protocol, coverage report | self-tests |

**Regression tests proven to fail.** Re-introducing the original bugs into a copy of the delivered tree turned **17 tests red** (round 1:
PiP ownership removed, single-flight removed, retry-from-any-state → 8 tests; round 2: substring placeholder, rounding,
overflow, `-1` length, "200 = Range" → 9 tests) and **no unrelated test**. Only some of the PiP tests discriminate; the
others document behaviour. Bugs 10 and 11 (worker/repository) and the Android wiring of bugs 1, 2 and 3 have no mutation proof,
because the code that contains them cannot run here. Log: `verification/phase7d_logs/mutation_rerun_on_delivered_copy.txt`.

---

## 3. Test results, exact counts

Generated by `scripts/partial_jvm_verify.py --write-status` (real Kotlin 2.2.21 compiler, JUnit 4.13.2, Truth 0.39 from apt —
older than the project's 1.4.x). Per-class table: `verification/TEST_STATUS.md`.

| | Declared | Executed | Passed | Failed | NOT executed |
|---|---:|---:|---:|---:|---:|
| Before Phase 7D (the "130") — **122 unit + 8 instrumented** | 130 | 59 | 59 | 0 | **71** |
| Added in Phase 7D (97 unit + 8 instrumented) | 105 | 83 | 83 | 0 | 22 |
| **Total** | **235** | **142** | **142** | **0** | **93** |

* **Correction to the Phase 7C report:** its "130" was 122 unit + 8 instrumented tests (the same counter reproduces 122 + 8 on the
  7C tree). So 7C's "71 not run" included the 8 instrumented tests; unit tests not run were 63.
* The 93 not executed: 77 unit tests (they import Android, Compose, Hilt, Room, Retrofit, OkHttp or Media3, or need a library the
  sandbox lacks) + all 16 instrumented tests (need a device). **They were not marked passed, deleted or replaced.**
* Of the 105 new tests, 22 are not executed: `HttpDemoProbeTest` ×9, 5 net-new `DemoBackendTest`, and the 8 instrumented.
* **One pre-existing test file was changed: `DemoBackendTest.kt`.** The probe API changed from `Boolean` to `ProbeResult`, so 2
  existing tests were adapted mechanically (`DemoProbe { … }` → `reachableWhen { … }`, same meaning), and **1 was deliberately
  rewritten** — the test that asserted the old "fail open" behaviour ("with nothing reachable the feed still shows everything"), because
  Phase 7D.5 requires the opposite (offline → only the bundled clips). No other existing test was touched.

Other checks, final tree (logs in `verification/phase7d_logs/`):

| Check | Result |
|---|---|
| `static_checks.py` | PASS |
| `syntax_check.py` (real Kotlin grammar) | PASS — 233 files, 0 syntax errors (syntax only) |
| `undefined_symbols.py` | PASS — 0 names outside the reviewed baseline (129 names; 8 added this phase, each reviewed as an external-library member) |
| `room_sql_check.py` | PASS — 45 `@Query` + 5 migration statements valid in real SQLite; migration-built tables match their entities |
| `hilt_graph_check.py` | PASS — 0 missing/duplicate bindings of the kinds modelled (approximation of Dagger) |
| `build_config_check.py` | PASS — catalog aliases, Room schema export wired, `android:exported`, resources, placeholder rules in sync |
| `config_parity_check.py` | PASS — Gradle copy and `BackendConfig` agree on 33 URLs |
| `verify_versions.py` | **PARTIAL** — 14 catalog versions confirmed on GitHub; 15 (AndroidX/AGP) cannot be checked here |
| `partial_jvm_verify.py` | **PARTIAL** — exit 3 by design |
| `compile_diff_triage.py` (whole-project compile, baseline vs now) | **PARTIAL** — 21 new error messages in changed files, **0 actionable**; all 21 follow from unresolved library types (see below) |
| `actionlint` 1.7.7 on `.github/workflows/ci.yml` (shellcheck on the `run:` blocks) | **PASS** — no findings. It checks syntax, expressions, action inputs and shell; it does not run the workflow. Log: `verification/phase7d_logs/actionlint_ci_yml.txt` |
| `verify_apis.py` (external APIs vs the libraries' own source on GitHub) | **PARTIAL** — 9 of 11 API groups found: 5 **at the pinned version** (Media3 `PlayerView.setControllerVisibilityListener` at 1.10.1; OkHttp `MockResponse.Builder`, `MockWebServer`, client timeouts, `Response` at 5.4.0) and 4 only on AndroidX's main branch (`WindowInsetsControllerCompat`, `WindowCompat`, `BackHandler`, `LifecycleResumeEffect`). **Not checked:** Room 2.8.0's `MigrationTestHelper` and `Migration` (Room 2.x source is no longer on `androidx-main` and no 2.8.0 tag was found), and the `Icons.Filled.Fullscreen` / `FullscreenExit` icons (source path not found) |
| All 10 self-tests | PASS |

**Review pass.** Because the Android-side changes cannot compile here, the whole diff of those files was read line by line. It
found one real compile error — `onVideoLoaded` called the `suspend` function `startPlaybackIfNeeded()` from a non-suspend
function — now fixed (the load callback is `suspend`; one new test pins it). A second, mechanical check — `compile_diff_triage.py` — compiles the Phase 7C tree and this one with the real compiler and lists the error
messages that are new in this one, minus "unresolved reference". Result: 21 new messages, all type-inference or annotation knock-ons of an
unresolved library type (`@RunWith(AndroidJUnit4)`, `PlayerView.ControllerVisibilityListener`, `onPauseOrDispose`, `collectAsState`, Room cursors),
and **0** of the kinds that do not come from a missing library (suspend call from ordinary code, a wrong parameter of a project function, a
redeclaration). Putting the suspend bug back made it report exactly that error. Together these are the only evidence that the Android code is
free of such mistakes; they are **not** a substitute for a build, and both are blind to anything involving a library type.

---

## 4. Checks that failed or went wrong during this phase

Disclosed rather than omitted:

* A new test used Truth's `isSameInstanceAs`, unavailable in the sandbox's Truth 0.39 → rewritten with `===` (works on both).
* The JVM harness tried to load a helper file (`TestVideos.kt`) as a test class → fixed (only files with `@Test`).
* My `DemoProbingTest` asserted *after* releasing the probe it was timing (a race in the test, not the code) → order fixed.
* My `formatBytes` test used a wrong constant (102,349 B is 99.9502 KB, which rounds to 100, not 99.9) → corrected after checking the arithmetic; the code was right.
* `undefined_symbols.py` flagged 8 new names → each reviewed at its use site as an external-library member before being added.
* The harness self-test showed the harness **under-counted** `@Test` written inline → fixed.
* The "130" in the Phase 7C report was mis-described (see §3).
* Three sandbox resets lost working files; recovery from checkpoint ZIPs lost nothing.
* An early script of mine aborted on a wrong anchor before writing anything; no partial edit remained.

---

## 5. Remaining known issues and limits

0. **The first real build failed** (Hilt 2.60 needs AGP 9; project is on AGP 8.13.2) — see §1, 7D.10. `verify_versions.py` had listed Hilt 2.60 as confirmed because the *tag exists*; it cannot see that versions fit each other, and this report's phrase "14 catalog versions confirmed on GitHub" means existence only. That was the first thing a real build exposed; treat the other catalog versions (AndroidX, Compose BOM, AGP) as unverified too.

1. **No Gradle build has ever run.** The Android-side Phase 7D code (Watch screen/ViewModel, `PlayerSurface`, `FullscreenSystemBarsEffect`, interceptor, `HttpDemoProbe`, `DownloadWorker`, `DownloadRepositoryImpl`, Settings, `NetworkConfigModule`, `app/build.gradle.kts`) is unverified; assume the first build may show compile errors.
2. **Fullscreen:** `PlayerView.setControllerVisibilityListener` is now confirmed in Media3 1.10.1's source, but the Fullscreen/FullscreenExit icons were not checked and nothing here was compiled. It does not force an orientation. Fullscreen is per Watch screen: leaving and returning to the same screen finds it still fullscreen; autoplay to the next video starts in normal layout.
3. **PiP:** eligibility is released on pause and re-claimed on resume; never tried on a device.
4. **Demo feed:** videos the feed cached while online can still appear offline from the local cache (opening one gives an honest error). The first feed lists only samples that answered within ~1.5 s; others appear on refresh. The probe checks one byte, so it cannot prove a host serves *every* range.
5. **Room:** no schema JSON exists; migration tests skip until it is committed; the version-1 `downloads` shape used by the migration test is inferred from the entity and the migration SQL.
6. **Downloads:** a COMPLETED row whose file vanished still reads "Completed" until playback is attempted (the repository then marks it FAILED). `DownloadsUiState.kt` remains a reconstruction.
7. **CI has never run.** It was linted with `actionlint` (clean), and a `chmod +x gradlew` step now precedes every Gradle use, because the executable bit can be lost when a project is pushed from Windows or from a ZIP. The Gradle wrapper jar is a valid jar, but the Gradle distribution is not checksum-pinned (`distributionSha256Sum` is absent) — optional hardening. Its emulator job uses Android 11 (API 30), so it does not exercise Android 14 foreground-service rules; `device_smoke.sh`'s logic was exercised only against a fake `adb`.
8. **Scripts** were run only on Linux. The JVM harness uses an older Truth than the project.
9. **`BACKEND.md`** lists what a backend must provide, generated from the client interface; no server exists and none was tested.
10. Still from earlier phases: captions UI, Explore placeholder, history not synced, no push for new uploads, `security-crypto` is an alpha.

---

## 6. Deliverables

| Deliverable | Status |
|---|---|
| Corrected project ZIP | **Provided** — `flowreel-phase7d.zip` (no `__pycache__`, `*.pyc` or `.venv`) |
| Debug APK | **NOT PROVIDED — not built** |
| Updated verification report | This file (the Phase 7C report is kept as `verification/PHASE_7C_REPORT.md`) |
| List of every modified file | `verification/phase7d_changed_files.txt` (90 files: 38 added, 52 modified) and the full diff `verification/phase7d.patch` |
| Bugs fixed / remaining issues | §2 / §5 |
| Unit-test results with exact counts | §3, `verification/TEST_STATUS.md`, `verification/phase7d_logs/` |
| Gradle build logs | **NOT PROVIDED — no build ran** |
| Lint report | **NOT PROVIDED — lint did not run** |
| Emulator/device screenshots | **NOT PROVIDED — no device or emulator was available** |
| Backup of modified files | The unmodified Phase 7C ZIP (`flowreel-phase7c-verification.zip`) is the backup; `phase7d.patch` reverses every change. |

## 7. Final acceptance criteria

| # | Criterion | Met? |
|---|---|---|
| 1 | All confirmed bugs fixed | **Fixed in code; the Android-side fixes are unverified** |
| 2 | New regression tests pass | **83 of 105 executed and passed; 22 not executed** |
| 3 | All 130 previous methods execute (or each blocked one documented) | **No — 59 ran; the other 71 are documented in `TEST_STATUS.md`** |
| 4 | Real Android Gradle build succeeds | **NOT VERIFIED** |
| 5 | Debug APK installs and launches | **NOT VERIFIED** |
| 6 | Playback and controls verified | **NOT VERIFIED** |
| 7 | Room schemas generated correctly | **No — not generated** |
| 8 | CI succeeds | **NOT VERIFIED — never ran** |
| 9 | Final ZIP contains the complete project | Yes |
| 10 | Every remaining limitation disclosed | Yes (this report) |

**Phase 7D is therefore NOT complete by its own definition.** Phase 8 has not been started.

## 7b. Open content (added at the user's request, after Phase 7D)

**What was built:** `OpenContentInterceptor` (in `core/network/.../open/`) answers the app's content routes — home feed, search, video, related,
playback, comments, creators — with real videos from **PeerTube** and the **Internet Archive**, mapped to the app's own DTOs; every other route
still goes to the demo backend. It is read-only (likes, follows and comments on these videos are refused with a clear message), downloads are
not offered yet, and the banner and Settings say "Open content". Route paths are generated from `FlowreelApiService.kt`, never typed by hand.
Sources are public APIs that need no key: PeerTube's REST API (listing needs no authentication, confirmed in PeerTube's documentation) and the
Internet Archive's search and metadata APIs. Vanced/Vidmate-style behaviour (taking YouTube's content, blocking its ads, downloading it) was
**declined**: it conflicts with the project's own rules and with YouTube's terms.

**Verified (executed here):** 34 JVM tests of the pure logic — id safety (a deep link cannot point the app at a private host), dates and runtimes,
HTML-to-text, category mapping, archive file choice, page tokens, query building including injection and Lucene-operator cases. A test of the
query builder found a real weakness (capital `OR`/`AND`/`NOT` in a title acted as operators), fixed. The whole-project compile with the real
compiler showed 17 new messages, all type-inference knock-ons of unresolved library types, and **none** naming a wrong DTO parameter.

**NOT verified:** that any of it runs. The mappers, the HTTP code and the interceptor were never compiled with their libraries or run; the
mapper tests (`OpenMappersTest`) exist but run only in CI. No PeerTube server, Sepia Search or Internet Archive was ever called from here (the
sandbox cannot reach them), so server names, parameters and the archive query syntax are from documentation and memory and may need fixing on a
device. Which listing servers answer, and how fast, is unknown.

## 7c. Quality option (added at the user's request)

**What was built:** a quality button next to the fullscreen button on the player (normal and fullscreen layouts), opening a menu of
**Auto plus the heights the stream really offers** (for example 1080p, 720p, 480p), tallest first. The menu is built from the tracks the player
reports (`onTracksChanged`), never from a fixed list, and picking a row caps the video height with Media3's track-selection parameters. A stream
with a single quality (a plain mp4, and every Internet Archive item) has nothing to choose, so **no menu is shown** rather than a menu that does
nothing. For PeerTube the app now prefers the server's adaptive HLS stream (the only kind whose qualities can be switched), and falls back to an mp4.

**Verified (executed here):** the menu logic (`QualityMenu`: 8 JVM tests). Every Media3 name the quality code uses was checked against Media3's own
source at the pinned version (1.10.1): `Tracks.Group`, `TrackSelectionParameters`, `Player` (`verify_apis.py`, EXACT strength). The whole-project
compile showed 3 new messages, all knock-ons of unresolved library types.

**NOT verified:** that the button appears, that a PeerTube HLS stream plays or that capping the height really changes the picture — none of it
was compiled with Media3 or run. The switch applies to the current video; a chosen cap stays for the next one.

## 8. Second verification pass (the delivered ZIP, extracted fresh)

Done again at the end, on an unzipped copy of the delivered file rather than the working tree: ZIP integrity; every check and every
self-test; the pinned requirements installed into a brand-new venv; skipped prerequisites giving exit 2; **32 numbers quoted by this
report re-counted**; the patch applied forward to the 7C tree and backward to this one; the original bugs re-introduced again.

It found these discrepancies, all now corrected:

* This report said `DownloadsUiStateEdgeCaseTest` has 16 methods (and 23 download tests); it has **15** (22). The totals were right.
* The mutation proof said 16 tests go red; on the final tree it is **17** (a test added later also catches the bug).
* The Hilt graph now has 146 dependencies, not the 145 of the Phase 7C report: Phase 7D added one `@Named("apiBaseUrl")` consumer in Settings. (Not a report error; an old number.)

Everything else matched. The CI workflow was then linted with `actionlint` (clean) and given the `chmod` step above. A further check was added afterwards, `verify_apis.py` (see §3): 9 of the 11 external API groups the new Android code relies on were found in the libraries' own source, 5 at the pinned version; 2 groups (Room 2.8.0's migration-test API) and the two fullscreen icons could not be checked. Not changed by any of this: no Gradle build, device run, APK, lint or CI result exists.

## 9. How to finish

0. **No git client? Use the GitHub web page only.** Upload `flowreel-bootstrap.yml` and `ci.yml` (delivered next to this ZIP) to the repository, move each into `.github/workflows/` (edit the file, put `.github/workflows/` in front of its name), then upload `flowreel-phase7d.zip` to the repository root. The bootstrap workflow unpacks the ZIP byte for byte, commits the project to `main`, starts CI (`ci.yml` has a `workflow_dispatch` trigger for this), and after every CI run copies the job results and the useful part of the failed logs onto the branch `ci-results`, so they can be read without the Actions page. Both files pass `actionlint` and have never run.
1. Put the project in a GitHub repository and let `.github/workflows/ci.yml` run. Download `debug-apk`, `emulator-smoke`, `room-schemas` and the test/lint reports from the run. Or, with JDK 17+, Android SDK 36 and a device: `./scripts/verify_on_device.sh`.
2. If the build fails, send the **first compile error** — the review found one such error by reading, so expect a few more.
3. Commit the downloaded `room-schemas` under `core/database/schemas/` (and build versions 1 and 2 from their commits for the older JSON); the migration tests then run instead of skipping.
4. Walk through the manual device checklist (`verification/PHASE_7C_REPORT.md` §10) and send the results.
