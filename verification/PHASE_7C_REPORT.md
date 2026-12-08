# Phase 7C — Verification Report

**Read this first.** Phase 7C could **not** be fully verified. The environment this work was done in has no
Android SDK, no access to Maven Central / Google Maven / the Gradle plugin portal, no `/dev/kvm`, and no device,
so a real Gradle build, an APK, an emulator run, and on-device screenshots were **impossible**, and none was produced.
Everything marked VERIFIED below was checked by a real tool whose output is saved under `verification/`;
everything else is marked NOT VERIFIED. No feature was added in this phase, and Phase 8 has not been started.

## 1. Environment (evidence: `verification/environment.txt`)

```
# environment probe, 2026-11-05T00:45:27Z
cpus: 1  ram_mb: 3990  /dev/kvm: ls: cannot access '/dev/kvm': No such file or directory
java       /usr/bin/java
javac      MISSING
gradle     MISSING
kotlinc    MISSING
adb        MISSING
emulator   MISSING
sdkmanager MISSING
aapt2      MISSING
ANDROID_HOME/ANDROID_SDK_ROOT: unset/unset
HTTP 000  Maven Central
HTTP 000  Google Maven
HTTP 000  Gradle plugin portal
HTTP 000  Gradle distributions
HTTP 000  Android SDK repository
HTTP 200  GitHub (allowed)
```
`kotlinc` shows MISSING only because it is not on `PATH`; it was downloaded from GitHub during this session to `/opt/kotlinc`
(Kotlin 2.2.21, the version in the catalog). Gradle 8.14.3 was likewise fetched from GitHub release assets. The sandbox has JRE 21 and 1 CPU / ~4 GB RAM.

## 2. Your ten requirements — status

| # | Requirement | Status | Evidence / reason |
|---|---|---|---|
| 1 | Clean build; fix all compile errors | **NOT DONE** (partial) | A real build is impossible here (see §3). A real compiler *did* compile 49 pure-Kotlin files, and mining its errors across all 213 files found **one corrupted file that would have broken `:feature:downloads`**; fixed (§4). Compile errors outside the pure subset are unknown. |
| 2 | Execute the unit tests | **PARTIAL** | **59 of 130** test methods ran under real JUnit 4.13.2, **0 failed**. **71 did not run** (they need Android/OkHttp/Retrofit/Room/serialization). §5. |
| 3 | Install the APK and run on a device/emulator | **NOT DONE** | No SDK, no device, no KVM; no APK can be built. |
| 4 | Verify the 3 bundled offline videos play | **NOT DONE** | Only the *files* were verified (§6). Playing them in the app was not. |
| 5 | Play, Pause, Resume, Seek, Retry, Fullscreen, Background, Player Service | **NOT DONE** | Needs a device. (A Retry bug was found and fixed by reading code, in the previous step; only its pure decision function was executed: 3/3 pass.) |
| 6 | Online sample videos: real connectivity and playback | **NOT DONE** | The sample hosts are unreachable from the sandbox (`curl` gives `000`); none of the URLs has ever been fetched by me. |
| 7 | Search, categories, related, comments, likes, follow, playlists | **NOT DONE** | `DemoBackendTest` (15 tests, the one that exercises these) needs OkHttp/Retrofit/serialization and **did not run**. Only `DemoCatalogTest` (5) ran. |
| 8 | No fake success, placeholder API, misleading internet errors, broken buttons | **CANNOT CERTIFY** | See §7: the placeholder API URL and the synthetic demo backend still exist *by design* (labelled in-app); the misleading error text was changed but not seen on a device; "no broken buttons" cannot be shown without running the app. |
| 9 | Fix root causes of failures and re-run | **DONE for what failed** | Failures found: the corrupted file (fixed, re-run: pass); my own checker missing it (fixed, with a self-test that first *failed*, then passed); two bugs in my scripts (fixed). |
| 10 | UI contrast, navigation, responsiveness | **PARTIAL** | Contrast **arithmetic** for every theme colour pair: executed, 5/5 pass. Rendered contrast, navigation and responsiveness: NOT verified. |

## 3. Build attempts (what actually happened)

| Attempt | Command | Result |
|---|---|---|
| 1 | `./gradlew --version` (the project's wrapper) | **Failed**: `org.gradle.wrapper.Install.forceFetch` threw a network exception — services.gradle.org is blocked. Log: `verification/build_attempt_1_wrapper.log` |
| 2 | Real Gradle 8.14.3 (from GitHub) `gradle help` | **Failed after ~1m21s**, at *root `build.gradle.kts` line 4*: `Plugin [id: 'com.android.application', version: '8.13.2'] was not found in any of the following sources … could not resolve plugin artifact` — Google Maven is blocked. **Consequence:** Gradle compiled and evaluated `settings.gradle.kts` (all 18 modules) and began the root build script; the failure is the unreachable plugin repository, not a project error. Log: `verification/build_attempt_2_gradle.log` |
| 3 | Real `kotlinc` 2.2.21 on the pure-Kotlin subset | **Compiled**: 49 main/generated files, then ran their tests (§5). `scripts/partial_jvm_verify.py` |
| 4 | `kotlinc` on all 213 sources, no Android jars, errors mined | 4,079 unresolved-reference errors, expected (missing libraries). After filtering names the project declares or imports: **121 distinct names**, each reviewed by hand, **all members/types of external libraries**; none is a missing project definition (`verification/undefined_symbols_baseline.txt`). `scripts/undefined_symbols.py` |
| 5 | tree-sitter Kotlin grammar over all 215 `.kt` + 20 `.kts` | **0 syntax errors.** (The grammar cannot parse annotated function types like `@Composable () -> Unit`; verified with minimal snippets; the annotation is blanked before parsing.) `scripts/syntax_check.py` |
| 6 | XML, YAML, manifest | All XML parses; `ci.yml`/`dependabot.yml` parse (CI has 3 jobs); every class named in our manifests exists in the sources (`FlowreelApplication`, `MainActivity`, `FlowreelPlaybackService`). |
| 7 | Compiler errors *other than* "unresolved reference" (about 390 of 4,469), triaged | **None is a project-only defect.** Each kind traces to an unresolved library type; one that looked real (`errorCode = parsed?.code`, `Int?` vs `String?`) was checked and is `String?` in a real compile. Per-kind counts and reasons: `verification/compiler_error_triage.md`. Honest limit: 7–40 examples per kind were read with their source; the rest were classified by identical message pattern. |
| 8 | **Room, with the real SQLite engine** (`scripts/room_sql_check.py`) | 12 entities → schema; **45 `@Query` statements** compiled by SQLite: **0 failing**. **5 migration statements** run: **0 failing**; the 2 tables they create match their entities **column-by-column and index-by-index** (what Room compares at runtime). Self-test: a planted nullability mismatch is caught. *My first version missed 3 of the 5 migration statements (they end in `.trimIndent()`), which I noticed only because it reported 2 where the file has 5.* |
| 9 | **Hilt dependency graph** (`scripts/hilt_graph_check.py`, an approximation) | 77 bindings, 145 dependencies: **0 missing, 0 duplicated**; self-test catches a removed provider. *The first run reported 21 "missing" bindings — every one was a blind spot of my checker (abstract `@Binds`, the library-provided `HiltWorkerFactory`, `@Provides` with an inferred return type), each confirmed by reading the module. None was a project bug.* |
| 10 | **Build-configuration mistakes** (`scripts/build_config_check.py`) | Every `libs.` alias used in the 20 build scripts exists in `libs.versions.toml` (**315 references, 63 distinct**, against 58 libraries / 8 plugins); the 4 manifest components that have an intent-filter declare `android:exported`; all 15 resource references (12 in XML, 3 `R.x.y` in Kotlin) resolve. Self-test catches a planted fault for each of the three. |

## 4. Defects found in this phase

1. **`DownloadsUiState.kt` was corrupted, and had been since Phase 5.** It held 18 lines: no `package` line and only `formatExpiry`. Missing from the whole project: `DownloadsUiState`, `DownloadAction`, `availableActions()`, `progressFraction()`, `formatBytes()` — all used by `DownloadsScreen`, `DownloadsViewModel` and the test. `:feature:downloads` could not have compiled. The likely cause is my own file recovery after a sandbox reset; my earlier "braces balanced, N files" checks could not see it, and my Phase 5 summary described functions that did not exist.
   **Fix:** rebuilt from `DownloadsUiStateTest` (the spec), the call sites, the DAO and `DOWNLOADS.md`; `formatExpiry` kept byte-identical. **Caveat:** that is a *reconstruction*. Its test passes (9/9) but the test was the spec, so that is weak evidence the original behaviour was identical; and `DownloadsScreen`/`DownloadsViewModel` — which use it — have not been compiled.
2. **My new undefined-symbol check failed its own self-test the first time**: it would have missed exactly this bug, because the name `progressFraction` was also declared as a property elsewhere. Fixed by judging a *call* only against function declarations; the self-test now passes, and the check surfaced 6 further names (all external, reviewed).
3. Two script bugs of mine (a regex that missed kotlinc's relative paths and reported "0 errors"; a `global` declared after use). Fixed.
4. Honest limit of all these checks: they find names declared **nowhere**. A wrongly-typed call, a signature mismatch, or anything involving library types is invisible to them. A real build is still required.

## 5. Test results

| Module | Test class | Kind | @Test count | Status | How / why not |
|---|---|---|---:|---|---|
| core/common | AnalyticsEventTest | JVM | 4 | EXECUTED: 4 passed, 0 failed | real JUnit 4.13.2 + kotlinc 2.2.21 |
| core/data | VideoMappersTest | JVM | 3 | NOT EXECUTED | 6: unresolved reference 'dto'. |
| core/data | PageTokenPagingSourceTest | JVM | 4 | NOT EXECUTED | imports androidx.paging.PagingSource |
| core/data | SettingsRepositoryImplTest | JVM | 4 | NOT EXECUTED | imports androidx.datastore.core.DataStore, androidx.datastore.preferences.core.PreferenceDataStoreFactory, androidx.datastore.preferences.core.Prefere |
| core/data | RefreshFailureTest | JVM | 4 | NOT EXECUTED | imports kotlinx.serialization.SerializationException |
| core/data | CommentValidationTest | JVM | 4 | EXECUTED: 4 passed, 0 failed | real JUnit 4.13.2 + kotlinc 2.2.21 |
| core/data | DomainErrorMappingTest | JVM | 6 | EXECUTED: 6 passed, 0 failed | real JUnit 4.13.2 + kotlinc 2.2.21 |
| core/database | CreatorDaoTest | instrumented (device) | 4 | NOT EXECUTED | needs a device/emulator |
| core/database | DownloadDaoTest | instrumented (device) | 4 | NOT EXECUTED | needs a device/emulator |
| core/designsystem | PaletteContrastTest | JVM | 5 | EXECUTED: 5 passed, 0 failed | real JUnit 4.13.2 + kotlinc 2.2.21 |
| core/download | FilenameSanitizerTest | JVM | 6 | EXECUTED: 6 passed, 0 failed | real JUnit 4.13.2 + kotlinc 2.2.21 |
| core/network | ApiContractTest | JVM | 10 | NOT EXECUTED | imports kotlinx.serialization.SerializationException, mockwebserver3.MockWebServer, mockwebserver3.RecordedRequest |
| core/network | ApiErrorHandlingTest | JVM | 6 | NOT EXECUTED | imports mockwebserver3.MockWebServer |
| core/network | DemoBackendTest | JVM | 15 | NOT EXECUTED | imports okhttp3.logging.HttpLoggingInterceptor |
| core/network | DemoCatalogTest | JVM | 5 | EXECUTED: 5 passed, 0 failed | real JUnit 4.13.2 + kotlinc 2.2.21 |
| core/network | TestSupport | JVM | 0 | NOT EXECUTED | imports mockwebserver3.MockResponse, mockwebserver3.MockWebServer, okhttp3.logging.HttpLoggingInterceptor |
| core/network | TokenAuthenticatorTest | JVM | 7 | NOT EXECUTED | imports mockwebserver3.Dispatcher, mockwebserver3.MockResponse, mockwebserver3.MockWebServer ... |
| core/player | PlaybackErrorMappingTest | JVM | 5 | NOT EXECUTED | imports androidx.media3.common.PlaybackException |
| core/player | PlayerMappersTest | JVM | 5 | NOT EXECUTED | imports androidx.media3.common.Player |
| core/ui | FormattersTest | JVM | 6 | EXECUTED: 6 passed, 0 failed | real JUnit 4.13.2 + kotlinc 2.2.21 |
| core/ui | SpokenFormatTest | JVM | 6 | EXECUTED: 6 passed, 0 failed | real JUnit 4.13.2 + kotlinc 2.2.21 |
| feature/downloads | DownloadsUiStateTest | JVM | 9 | EXECUTED: 9 passed, 0 failed | real JUnit 4.13.2 + kotlinc 2.2.21 |
| feature/watch | AutoplayNextTest | JVM | 5 | EXECUTED: 5 passed, 0 failed | real JUnit 4.13.2 + kotlinc 2.2.21 |
| feature/watch | PlaybackStartTest | JVM | 3 | EXECUTED: 3 passed, 0 failed | real JUnit 4.13.2 + kotlinc 2.2.21 |

**23 test classes (130 test methods) exist in the project. 11 classes / 59 methods were EXECUTED (all passed); 12 classes / 71 methods were NOT executed.** (`TestSupport.kt` is a helper with no tests.)

How the executed ones ran: real `kotlinc` 2.2.21 + JUnit 4.13.2 on the **Truth 0.39 from apt** (the project uses Truth 1.4.x). Three executed test classes used **code copied verbatim out of larger files that otherwise need Android** (no edits): `PaletteContrastTest` ran against `ColorRoles` + `Palette` from `Color.kt`; `AutoplayNextTest` and `PlaybackStartTest` ran against the two pure functions at the end of `WatchViewModel.kt`. Raw results: `verification/jvm_partial_results.txt`. **Pass/Fail summary: 59 passed, 0 failed, 71 not run.**

## 6. What is VERIFIED, and how

| Claim | How it was checked |
|---|---|
| The 3 bundled clips are valid media | `ffmpeg -v error -i clip_N.mp4 -f null -`: decodes fully with no errors; H.264 Main 640×360 + AAC 44.1 kHz stereo, 15.0 s, `moov` before `mdat`. Sizes 700,150 / 944,581 / 142,106 bytes. *This verifies the files, not that the app plays them.* |
| Every Room `@Query` and migration statement is valid against the entity schema; migration-created tables equal their entities | `scripts/room_sql_check.py` — real SQLite (not Room's own processor, which cannot run here) |
| No missing or duplicate Hilt binding *of the kinds the checker models* | `scripts/hilt_graph_check.py` — a text-based approximation of Dagger; it does not model scopes, components or multibindings |
| Every version-catalog alias used in a build script exists; every manifest component with an intent-filter declares `android:exported`; every resource reference resolves | `scripts/build_config_check.py` (text-based; ignores resource qualifiers and library-provided resources) |
| Theme colour pairs meet WCAG AA (text 4.5:1, outlines 3:1) in light and dark | `PaletteContrastTest`, executed, 5/5 |
| Formatting, filename sanitising, comment validation, error mapping, spoken durations, analytics-event shape, demo-catalogue integrity, autoplay-next and retry decisions | The executed classes in §5 |
| `settings.gradle.kts`, 20 build scripts and all sources are syntactically valid | Gradle itself, plus tree-sitter |
| No file has a missing/mismatched `package`; no project-defined name is used but undefined (outside the reviewed external set) | `scripts/undefined_symbols.py`, the package scan |

## 7. NOT VERIFIED (do not treat as working)

* That the project **compiles** as a whole; that an **APK** builds, installs, or starts. **Release/R8 build. CI** — never run.
* Playback of any video in the app: the 3 bundled clips (the `asset:///` path through Media3's default data source is an assumption), the online samples, **Play / Pause / Resume / Seek / Retry / Fullscreen / Background / PiP / lock-screen controls / the player service / the foreground service on Android 14**.
* The error panel and Retry on a failed video; the connection-failure path of the playback manager.
* Search, categories, related videos, comments, likes, follow, playlists, downloads — on a device **or** in `DemoBackendTest`.
* Online sample reachability — the URLs have never been fetched by me. The app probes them on the device and hides any that do not answer; whether any answers is unknown.
* Thumbnails of the bundled clips (`file:///android_asset/…` through Coil is an assumption).
* Whether misleading errors are gone on screen; whether any button is broken; navigation; responsiveness; rendered contrast; large-font, rotation and dynamic-colour behaviour.
* That **KSP, Dagger/Hilt and Room's processors accept the project** — the SQL and Hilt checks above only approximate them; neither processor could run.
* Versions of AndroidX, AGP, `security-crypto` (Google Maven only); Room schema JSON (not generated; migration tests cannot run).
* `scripts/verify_on_device.sh` has **never been run**.

## 8. Known issues and risks

1. **No full build has ever been performed by me.** Expect compile errors outside the pure subset; the corrupted file above is evidence that such errors exist.
2. `DownloadsUiState.kt` is a reconstruction (§4.1) — review `DownloadsScreen`/`DownloadsViewModel` first when compiling.
3. **Placeholder API:** the app's API base URL is still `https://api.flowreel.example.com/v1/`, and there is no backend. By default the app therefore runs in **demo mode** (synthetic data and a fake "Demo User", labelled by a banner and a Settings row). That is not a real backend. Release builds refuse to build in this state.
4. Demo-mode "success" (likes, follows, comments, playlists) is synthetic and resets when the process dies.
5. Online samples: first feed load may wait up to ~6 s for reachability probes; a host that removes a file after the probe still causes a playback error (which now shows a message and Retry).
6. Unverified platform behaviour: Android 14 foreground-service rules; notification permission handling; PiP; warm-start deep links possibly navigating twice.
7. `security-crypto` is alpha; Room schemas are not committed (CI will fail until they are).
8. Known feature gaps (unchanged, not touched in this phase): no captions UI (also the main accessibility gap), Explore is a placeholder, history is not synced, no new-upload push notifications.
9. Other truncated or corrupted files may exist that no check here can see; the scans that exist (package line, undefined names, compiler-error triage, SQL, Hilt) found only the one.
10. `.github/workflows/ci.yml`, `scripts/verify_on_device.sh` and `scripts/device_smoke.sh` have never run on a real runner or device. The smoke script's *decision logic* was exercised only against a fake `adb` (5 scenarios: healthy, crash, pause that did not pause, no media session, failed install); its reading of `dumpsys media_session` assumes AOSP's output format.
10. The only real device screenshot is the one you supplied earlier; it predates this phase (older colour palette), so it is not evidence about the current build.

## 9. Deliverables

| Asked for | Delivered? |
|---|---|
| Complete corrected project ZIP | **Yes** — `flowreel-phase7c-verification.zip` |
| Debug APK | **No.** It cannot be built here (no SDK, no dependency access). |
| Build report | **Yes** — this file, plus the logs in `verification/` |
| Test results (Pass/Fail) | **Yes** — §5: 59 passed, 0 failed, 71 not run |
| Known-issues list | **Yes** — §8 |
| Actual device/emulator screenshots | **No.** There is no device or emulator; I will not substitute mock-ups. |

## 10. How to finish the verification on your machine

**If you have no Android SDK or device of your own — use GitHub Actions.** Put the project in a GitHub repository; the workflow is
`.github/workflows/ci.yml`. A push runs, on GitHub's runners (which have the Android SDK): the static checks, a clean build, the unit
tests, lint, the R8 release build, the Room tests on an emulator, and an **emulator smoke run** (`scripts/device_smoke.sh`: installs the
debug APK, opens the first *bundled* clip by deep link, drives pause / resume / Home, takes screenshots, and scans logcat for crashes).
From the run page you can download the artifacts `debug-apk`, `emulator-smoke` (screenshots and logs) and the test/lint reports.
**This workflow has never run.** Its emulator is Android 11 (API 30), so it does not exercise Android 14's foreground-service rules;
an emulator cannot say whether audio is audible; and a step the script marks `NOT DETERMINED` is *not* a pass but also does not fail the job.


Needs: JDK 17+, the Android SDK (platform 36), one connected device or emulator.

```bash
./scripts/verify_on_device.sh      # clean build, unit tests, lint, R8 release, install, smoke run, screenshots, logcat
```
It writes `verification/run-<timestamp>/REPORT.md` (PASS/FAIL from real exit codes), the screenshots, logcat and the unit-test summary. Please send me that folder, plus the **first compile error** if the build fails. Then check by hand and tick:

- [ ] Bundled clip 1, 2, 3 each plays, with sound ("(bundled)" in the Home feed)
- [ ] Pause, Resume, Seek (drag the bar), fullscreen, rotate
- [ ] Press Home: audio continues and the notification has controls; lock the screen
- [ ] Turn on airplane mode, open an online sample: you should see a message and **Retry**; turn it off and tap Retry
- [ ] Online samples listed in the feed play (note which ones are missing)
- [ ] Search, a category chip, related videos, comments (sign in first), like, follow, a playlist
- [ ] No screen shows a false "No internet connection"; no button does nothing
- [ ] Text is readable in light and dark; nothing is cut off at a large font size
