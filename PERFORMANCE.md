# Performance

**No performance number in this repository has been measured.** The app has never
run. What follows is what was designed in, what Phase 7 added, and how to find out
whether it's enough — in that order, because the last part is the one that counts.

## Designed in (by reading, not by profiling)

* Lists use stable `key`s and Paging 3 with network-bounded page sizes; Coil decodes
  at display size and cancels on scroll-away.
* Home feed: Room is the source of truth via a `RemoteMediator`; remote keys live in
  their own table so a refresh can't orphan a page.
* Playback progress is throttled (a Room write every 10 s while playing, flushed once on exit);
  download progress every ~512 KB and notification updates ~1/s.
* `StateFlow`s use `WhileSubscribed(5_000)`; screens don't poll.
* WorkManager's initializer is removed (on-demand, via Hilt), Coil's loader is lazy.
* Network: a response is parsed once; lists of videos are cached individually so
  Watch Later / playlists don't re-fetch.

## Added in Phase 7

* **StrictMode (debug only, log-only)** reports main-thread disk/network access and leaked
  closables. It's how Rule 4 gets checked on a device — read logcat for `StrictMode`.
* **Compose stability config** (`stability_config.conf`, applied to every Compose module
  from the root build): `:core:model` is a plain-JVM module the Compose compiler can't
  analyse, so every model counted as unstable and list rows recomposed with their parent.
  The models are immutable, so they're declared stable.
* **Compose compiler reports**: `./gradlew :feature:home:assembleRelease -Pflowreel.composeReports`
  writes `build/compose_reports` and `compose_metrics` — look for `unstable` params on
  composables in hot lists.
* LeakCanary is already a `debugImplementation`.

## Not done — and how to find out

| Gap | Do this |
|---|---|
| No baseline profile | Add a `:baselineprofile` module (Macrobenchmark + Baseline Profile Gradle plugin) and generate on a real device; add `androidx.profileinstaller` |
| No startup measurement | Macrobenchmark `StartupTimingMetric` cold/warm; watch for `MainViewModel`'s DataStore read and the MediaController connect at launch |
| No scroll jank measurement | `FrameTimingMetric` on Home and on Watch (the heaviest LazyColumn: metadata, actions, comments, related) |
| The MediaController connects in `PlaybackManager`'s `init`, i.e. as soon as `MiniPlayerViewModel` is created — which is at launch, because the mini-player is composed alongside the nav graph | Measure; if it shows in startup, connect lazily on first playback |
| Unbounded Coil disk cache defaults | Set an explicit size once you know your thumbnail volume |
| Debug logging via `HttpLoggingInterceptor.BASIC` | Verify release is `NONE` (it is in `NetworkModule`) |

Use a **release-like** build (`minify` on, debuggable off) for every measurement; debug
Compose is several times slower and tells you nothing.
