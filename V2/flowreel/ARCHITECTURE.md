# Architecture

## Layering

Clean Architecture, three layers, strict dependency direction (arrows point
toward the thing being depended on; nothing ever points backward):

```
:app  ──depends on──>  :core:data  ──depends on──>  :core:network
                              │                            │
                              ├──depends on──>  :core:database
                              │
                              └──depends on──>  :core:common ──> :core:model
:app  ──depends on──>  :core:designsystem ──> :core:model
```

- **`:core:model`** — pure Kotlin, zero Android dependency, zero framework
  dependency. Nothing in here knows about Retrofit, Room, or Compose. This is
  deliberate: domain types must be constructible and testable without an
  emulator, and must never leak a persistence or transport detail (e.g. no
  `@Serializable` or `@Entity` annotation ever appears on a type in this
  module).
- **`:core:network`** and **`:core:database`** — each owns its own DTOs/
  Entities, and neither depends on `:core:model`. This is the opposite of
  what looks natural at first (`VideoDto` and `Video` look similar — why not
  just reuse one class?) but it's the whole point of Clean Architecture's
  boundary: a backend field rename or a Room schema migration should never
  force a change to the domain type the UI renders, and vice versa. The
  translation happens in exactly one place.
- **`:core:data`** — owns the mappers (`VideoMappers.kt`, `CreatorMappers.kt`)
  and the repository implementations that stitch network + database +
  domain together. **This module is not in the module list the project brief
  specified** (Section 16 lists `:core:common/network/database/model/ui/
  designsystem/player/download` but no `:core:data`) — it was added because
  repository *interfaces* need a shared home that multiple feature modules
  can depend on without depending on each other, and putting them directly
  in `:core:network` or `:core:database` would violate the DTO/Entity vs.
  domain-model separation above. This mirrors Google's own "Now in Android"
  reference architecture.
- **`:core:common`** — cross-cutting utilities with no feature-specific
  knowledge: `DispatcherProvider` (Rule 13, testable coroutines),
  `NetworkMonitor` (Rule 12, event-driven connectivity, no polling),
  `DataResult`/`DomainError` plumbing, `AppLogger` (Section 44).
- **`:core:designsystem`** — Compose theme and design tokens only. Depends on
  `:core:model` for exactly one type (`ThemeMode`) and nothing else — it does
  **not** depend on `:core:data`, so no design-system file can accidentally
  reach into a repository.

### Why `:core:data`, and why some repositories are interface-only right now

`VideoRepository`, `SearchRepository`, `HistoryRepository`,
`SettingsRepository`, and `AuthRepository` are interfaces **with real,
working implementations** as of Phase 1 — Auth is included now (not deferred
to a later phase) because the network layer's 401-refresh `Authenticator`
needs a working session store to exist from day one, otherwise nothing in
`:core:network` can be exercised at all.

`CreatorRepository`, `PlaylistRepository`, and `DownloadRepository` are
**interfaces only** right now, explicitly commented with which phase
implements them (6, 3, and 5 respectively, matching the product brief's own
phase plan). They are declared now so:

1. Feature modules built in earlier phases can already depend on the
   *shape* of a contract that doesn't fully exist yet, without churn later.
2. `RepositoryModule.kt` deliberately does **not** `@Binds` these three —
   binding an interface with no implementation would fail Hilt's
   compile-time graph validation. That failure is a feature: it means the
   dependency graph itself prevents any code from accidentally depending on
   a repository that isn't real yet, rather than silently resolving to a
   stub that returns fake data.

## The MediaSourceProvider capability boundary (Section 4/23)

`PlaybackCapabilities` (in `:core:model`) is the single source of truth for
what a given video is allowed to do, and it is **always populated from the
backend response**, never inferred from `MediaProviderType` or content type
in client code. This is enforced structurally: `VideoDto.capabilities` is a
required field in the DTO (`PlaybackCapabilitiesDto`, non-nullable), so a
backend response that omits it fails to deserialize rather than silently
defaulting to "everything allowed." When Phase 2's Watch screen and Phase
4/5's player/download code read `video.capabilities.pipAllowed` or
`.downloadToDeviceAllowed`, they are reading a value that only the backend
could have set to `true` — no client-side code path can flip it.

`MediaProviderType.YOUTUBE_OFFICIAL` exists in the model today so the
capability-driven UI pattern is already correct end-to-end, but no
YouTube-specific playback code exists yet (and won't, beyond the officially
documented/sanctioned embedding and Data API mechanisms called out in the
product brief — see Section 22).

## Deliberate version choices (checked 2026-09-11)

A few places in this codebase intentionally use a slightly older, better-
established API surface instead of the newest available library, because
writing confident, correct code against an API this assistant has not
verified in detail is worse than using a mature, well-documented one:

- **Navigation**: uses `androidx.navigation:navigation-compose` 2.9.x rather
  than the newer `androidx.navigation3` line. Both are supported by Google
  as of mid-2026; Navigation 3 is the forward-looking recommendation, but its
  API (entries, back stack, `NavDisplay`) is different enough from
  Navigation 2.x that migrating is a deliberate, scoped piece of work for a
  later phase rather than something to do silently while building Phase 1.
- **Room**: uses the 2.8.x line rather than the new Room 3.0.0 (a
  Kotlin-Multiplatform-ready rewrite that shipped mid-2026). Room 2.8.x
  remains fully supported for Android-only apps like this one, and its
  `@Entity`/`@Dao`/KSP-based API is exactly what's used throughout
  `:core:database`.
- **`androidx.security:security-crypto`** (used for `AuthTokenStore`'s
  `EncryptedSharedPreferences`) has been in alpha for a long time upstream.
  It's still the standard documented mechanism for encrypted local key/value
  storage, but re-check
  https://developer.android.com/jetpack/androidx/releases/security for a
  stable replacement before a real release, and pin the exact alpha version
  your team has security-reviewed.
- A handful of fast-moving micro-library versions (KSP's exact patch,
  `kotlinx.serialization`, `kotlinx.coroutines`, Coil 3) are marked
  `# verify` directly in `gradle/libs.versions.toml` — reconcile with a
  dependency-update run before CI.

## Error handling pipeline (Section 29)

```
OkHttp response (non-2xx)
  → ResponseValidationInterceptor throws ApiException(httpCode, errorCode, message, retryAfterSeconds)
  → repository catches it in runCatching { }
  → Throwable.toDomainError() maps it to a typed DomainError (Network/Auth/Permission/NotFound/Quota/Unknown)
  → repository returns DataResult.Error(domainError)
  → ViewModel (Phase 2+) maps DomainError to a user-facing string — never a stack trace, never a raw HTTP code
```

401 specifically never reaches a repository as a generic error: OkHttp's
`TokenAuthenticator` intercepts it first, attempts exactly one silent
refresh via `AuthTokenStore`, and only lets the 401 propagate (as
`DomainError.Auth(requiresSignIn = true)`) if that refresh itself fails —
matching Flow G in the product brief (session expires → refresh → recover →
sign in again).

## What Phase 1 deliberately does not include

- No feature modules yet (`:feature:home`, `:feature:search`, etc.) — the
  `:app` module currently depends on `:core:data` directly to wire
  navigation and DI for the placeholder screens; this dependency is expected
  to be removed once feature modules exist in Phase 2, at which point `:app`
  should only depend on feature modules plus `:core:designsystem` and
  navigation.
- No `:core:player`, `:core:ui`, or `:core:download` modules — declared as
  commented-out `include()` lines in `settings.gradle.kts` for Phases 2, 2,
  and 5 respectively.
- No Paging 3 wiring yet — `VideoDao.pagingSourceByCategory` exists as a DAO
  method, but the `Pager`/`RemoteMediator` that turns it into a `Flow<PagingData<Video>>`
  is built in Phase 2 alongside the Home feed UI that actually needs it.
- No real backend — `FlowreelApiService` is a complete, correct contract,
  but there is nothing running at `BuildConfig.API_BASE_URL` yet. The app
  builds and the nav skeleton runs regardless, since no Phase 1 screen calls
  the network.

## Phase 2 additions

- **`:core:player`** (new) — the Section 16 `PlaybackManager` abstraction,
  backed today by `ExoPlayerPlaybackManager`, a raw-ExoPlayer, foreground-only
  implementation bound as an application-scoped Hilt singleton. See
  `PLAYER.md` for the full design and the Phase 4 upgrade path to a
  `MediaController`-backed implementation for background playback.
- **`:core:ui`** (new) — shared Compose components used by Home, Search, and
  Watch: `VideoCard`, `VideoThumbnail`, loading skeletons, `EmptyState`/
  `ErrorState`/`OfflineBanner`, `ActionButton`, and `PlayerSurface` (the one
  place a Media3 `PlayerView` gets created). Depends on `:core:model` and
  `:core:designsystem` only — never on `:core:data` — so no shared component
  can accidentally reach into a repository.
- **`:feature:home` / `:feature:search` / `:feature:watch`** (new) — the
  first feature modules. Each follows the same shape: a `UiState` sealed
  type or data class for screen chrome, a `HiltViewModel`, and a
  `@Composable` screen function that takes only callbacks and a
  `hiltViewModel()`-provided ViewModel — no feature module depends on
  another feature module or on `:app`.
- **Paging 3, for real** — `VideoDao.pagingSourceByCategory` (Phase 1's
  forward-reference) turned out to be the wrong shape once the Home feed was
  actually built: a video can belong to more than one feed (the "ALL" feed
  and a category feed) with a different position in each, which a single
  `category` column can't express. It's been replaced by a
  `video_feed_entries` join table (`VideoFeedEntryEntity`/`FeedDao`) plus a
  `remote_keys` table (`RemoteKeyEntity`/`RemoteKeyDao`) that
  `HomeFeedRemoteMediator` uses to track each feed's next-page token. This
  is schema version 2, with a real `MIGRATION_1_2` — no destructive fallback.
  Search results use a simpler, deliberately uncached `PagingSource` instead
  of a `RemoteMediator` — see `SearchResultsPagingSource`'s doc comment for
  why a search result list doesn't get the same offline-caching treatment as
  the Home feed.
- **`ApplicationScope`** (new, in `:core:common`) — a Hilt-provided
  `CoroutineScope` for the one class of work that must outlive a ViewModel:
  flushing final playback progress in `WatchViewModel.onCleared()`, where
  `viewModelScope` is already cancelled by the time that callback runs. This
  is a narrow, documented exception — everywhere else keeps using
  `viewModelScope`.
- **Interim behavior, called out honestly**: `WatchViewModel` pauses
  playback in `onCleared()` (i.e., when the user navigates away from Watch)
  rather than letting it continue silently in the background. Section 9's
  mini-player — the actual UI that would justify audio/video continuing
  after the user leaves the Watch screen — doesn't exist until Phase 3.
  Playing on with zero visible controls in the meantime would be a
  confusing dead end, so Phase 2 deliberately stops it instead; this
  behavior is removed the moment the mini-player lands.

## Phase 3 additions

- **The mini-player, for real (Section 9)**. `PlaybackManager` gained a
  `stop()` method (Phase 2 didn't anticipate needing a full "clear the
  current media" operation, only pause/play). `MiniPlayerViewModel` and
  `MiniPlayerHost` live in `:app`, not a feature module or `:core:ui` —
  the mini-player is app-shell chrome that spans every screen, not owned by
  any one feature, matching how `FlowreelNavHost` itself lives in `:app`.
  It's deliberately composed as a `Scaffold`-level sibling of `NavHost`
  (not inside any `composable {}` destination), so `hiltViewModel()`
  resolves its ViewModel against the Activity and it survives navigation
  instead of being recreated per screen. The presentational `MiniPlayer`
  composable itself lives in `:core:ui` and is fully stateless (Section 46).

  `WatchViewModel.onCleared()` no longer pauses playback — Phase 2's
  interim "no mini-player exists yet, so stop rather than play on
  invisibly" rule is gone now that there's a real surface (the
  mini-player) for that continued playback to show up in. This is still
  purely in-app foreground continuation, not OS-level background playback
  (Section 10, Phase 4) — no `backgroundPlaybackAllowed` capability check
  is needed here, because ExoPlayer keeps rendering audio/video regardless
  of whether a `PlayerView` is currently attached to it; Phase 4's gate is
  about surviving the *app* leaving the foreground, which is a different
  problem the mini-player alone doesn't solve.

- **Corrected Phase 1/2's "save" ambiguity.** `VideoRepository.setSaved()`/
  `observeSavedVideos()` toggled a plain `isSaved` column on `VideoEntity`
  that was never actually wired to any screen, and conflated two different
  ideas: a possible server-mirrored bookmark flag, versus what Section 53's
  Library screen actually means by "Watch Later" — a dedicated, locally
  stored list. Phase 3 introduces `WatchLaterRepository`, backed by the
  `WatchLaterEntity`/`WatchLaterDao` table that Phase 1 already created for
  exactly this purpose but never used. The old methods are removed; `Video.isSaved`
  stays on the model (harmless, still mirrors whatever the backend
  contract returns) but is documented as not currently driving any UI.
- **Playlists, implemented for real.** Phase 1 left `PlaylistRepository` as
  an interface-only contract; Phase 3 implements it, adds the missing
  `DELETE /playlists/{id}` endpoint Section 21's original list omitted, and
  resolves `PlaylistItemEntity` rows to full `Video` objects by combining
  Room's item-metadata query with `VideoDao.observeByIds()` — deliberately
  NOT via a join-query returning a custom POJO, since the per-item
  `position`/`addedAt` metadata already comes from `observeItems()` and
  re-deriving it from a joined `VideoEntity` projection would just be more
  code for the same result.
- **`VideoRepository.resolveToVideos()`** (new, `:core:data/util`) —
  factors out the "resolve a list of history entries into full Video cards,
  most-recent first" logic that both Home's Continue Watching row (Phase 2)
  and the new History screen need, as a small top-level extension function
  rather than introducing a use-case layer for one shared calculation.
- **`VideoCard`'s context menu is real now.** Section 6 asked for a "context
  menu" and a "save/watch-later action"; Phase 2 left the `onMoreClick`
  callback as an inert `{}` on every screen. Phase 3 replaces it with a
  `DropdownMenu` offering "Save to Watch Later" and "Share" — deliberately a
  one-way "add" action rather than a live toggle, since showing accurate
  saved/unsaved state on every card in a fast-scrolling Paging 3 feed would
  require joining the watch-later table into the Home/Search feed queries,
  meaningful added complexity for a menu action whose main job is simply
  "save this." The Watch screen's own Save button — a single video, not a
  scrolling list — does show live, correctly-toggling state, via
  `WatchLaterRepository.observeIsSaved()`.

## Phase 4 additions

- **`FlowreelPlaybackService : MediaSessionService`** (new, `:core:player/service`) —
  the real ExoPlayer and `MediaSession` now live in a genuine Android
  service, not in an app-singleton class. `MediaControllerPlaybackManager`
  replaces `ExoPlayerPlaybackManager` as `PlaybackManager`'s implementation,
  and is a thin client that talks to the service exclusively through a
  `MediaController`. Full design, including the `onTaskRemoved` capability
  gate that makes "only background-playback content the backend actually
  authorized" real, is in `PLAYER.md`.
- **The media notification and lock-screen controls are not hand-built.**
  `MediaSessionService`'s own `DefaultMediaNotificationProvider` reads
  title/artist/artwork directly from the current `MediaItem`'s
  `MediaMetadata`, which `PlayerMappers.toMediaItem()` now populates from
  `PlaybackSource`. No `NotificationCompat.Builder` and no custom
  `MediaSession.Callback` exist anywhere in this codebase for this — Media3's
  defaults already cover Section 10's full transport-command list and
  Section 11's metadata requirements.
- **`PlaybackSource` grew display and capability fields** (`title`,
  `creatorName`, `artworkUrl`, `backgroundPlaybackAllowed`, `pipAllowed`) —
  Phase 2 didn't need them (nothing consumed a notification or a
  background-continuation decision yet); Phase 4 does. `VideoRepositoryImpl.getPlaybackSource()`
  composes them from the already-cached `Video` rather than adding a second
  network round trip, since `WatchViewModel` always calls `getVideo()` before
  `getPlaybackSource()`.
- **A corrected claim, called out honestly.** `PLAYER.md` originally said
  Phase 4 would require zero `PlaybackManager` interface changes, reasoning
  that `MediaController` also implements `Player`. That held for every
  method except one: connecting to a service is asynchronous in a way a
  locally-built `ExoPlayer` never was, so `getPlayer(): Player` became `val
  player: StateFlow<Player?>`. See `PLAYER.md`'s "The one interface change"
  section for the full reasoning — pretending otherwise would have meant
  either blocking the main thread or silently dropping early commands.
- **Runtime `POST_NOTIFICATIONS` request** (new, `:app/NotificationPermission.kt`) —
  declared in `:core:player`'s manifest, requested once at app start on API
  33+; without it the service and MediaSession still work, but the
  notification silently never appears.
- **Manifest ownership moved.** The `FOREGROUND_SERVICE`,
  `FOREGROUND_SERVICE_MEDIA_PLAYBACK`, `POST_NOTIFICATIONS`, and `WAKE_LOCK`
  permissions Phase 1 flagged as "added in Phase 4" now live in
  `:core:player`'s own `AndroidManifest.xml`, merged in automatically by
  AGP — not in `:app`'s manifest — so the module that needs them is the one
  that declares them.

## Phase 5 additions

- **`:core:download`** (new) — `DownloadWorker` (a `@HiltWorker`), `DownloadFiles`,
  `FilenameSanitizer`, and a *separate*, interceptor-free `OkHttpClient`
  (`@DownloadHttpClient`). It depends on `:core:database` but deliberately
  **not** on `:core:network`. Two unqualified `OkHttpClient` bindings would be
  a Hilt conflict, hence the qualifier. Full design in `DOWNLOADS.md`.
- **`DownloadRepositoryImpl`** replaces Phase 1's interface-only contract. With
  it, every repository except `CreatorRepository` (Phase 6) is real.
- **`:feature:downloads`** (new) — storage summary, Wi-Fi-only switch, and rows
  whose actions come from one tested pure function.
- **Picture-in-Picture** — `PipSupport` in `:core:player`; see `PLAYER.md`.
- **Schema v3** (`MIGRATION_2_3`): `downloads` gains `creatorName` and
  `quality`, which Section 30's list needs and Phase 1 omitted. Real
  migration, still no destructive fallback.
- **WorkManager + Hilt**: `FlowreelApplication` is a `Configuration.Provider`
  using `HiltWorkerFactory`, and the default initializer is removed in the
  manifest — without both, `@HiltWorker` classes can't be constructed.
- **Offline-first playback**: `WatchViewModel` prefers a usable local file.
- **Bugs found by reading my own code before shipping it** (none were caught
  by a compiler — see README's verification note): a `return@use` pointing at
  the wrong nested lambda; a worker that would retry a `416` forever; two
  writers racing on `PAUSED`; cancel/delete unable to find an in-progress
  download's file; the server's raw `fileName` being used despite Section 14;
  an `internal` helper imported across modules; and a smart-cast across a
  module boundary.

## Phase 6a additions

- **Settings that are real.** `:feature:settings` only contains controls with
  behavior behind them: theme and dynamic color drive `FlowreelTheme` through
  `MainViewModel`; **Autoplay** and the new **Autoplay next** are read by
  `WatchViewModel`; Wi-Fi-only is read when a download is enqueued; the two
  "clear history" actions clear. From Section 31's list, *default video
  quality, data usage, cache size* and *notification categories* are
  deliberately **absent rather than inert** (the first needs a player-side
  quality override, the last lands with notifications in 6b). Section 31's
  "Account" row lives on the Profile screen instead of looping back to it.
- **Theme, wired for real** (deferred since Phase 1). `MainActivity` draws
  nothing until DataStore has been read — a few frames — instead of flashing
  the wrong theme or blocking the main thread on the read. It also re-styles
  the system bars from the *app's* resolved dark mode: `enableEdgeToEdge()`'s
  default follows the *system* setting, so forcing Dark on a light-mode phone
  would otherwise leave dark status-bar icons on a dark background.
  `ThemeMode.resolveDark()` is the single place that decision is made.
- **Autoplay next** (`autoplayNextId`, unit-tested) lets only the Watch
  screen that *owns* the ended video advance, because several Watch
  ViewModels can sit on the back stack all hearing the same `PlaybackEnded`
  from the one shared player. In-app behavior only: once playback continues in
  the mini-player there is no Watch ViewModel left to advance it.
- **OIDC sign-in** (`:feature:profile/auth/OidcAuthenticator`) — authorization
  code + PKCE in a Custom Tab; the password never touches the app. Full
  design, including a **contract assumption about the refresh endpoint you
  must confirm**, is in `SECURITY.md`. The `AuthorizationService` is created
  lazily and disposed after each attempt; the user backing out of the browser
  is `Cancelled`, never shown as an error.
- **The Profile screen reacts to the session, it doesn't own it.** Who is
  signed in comes from `AuthRepository` (the encrypted store), so a failed
  token refresh anywhere in the app flips Profile — and Playlists — to
  signed-out by itself. Playlists' signed-out state now offers "Go to
  Profile" rather than "coming in a later phase."
- **Backup rules** (`backup_rules.xml`, `data_extraction_rules.xml`) exclude
  shared preferences and downloads. Found while writing `SECURITY.md`: with
  `allowBackup="true"` and no rules, a restore could put the encrypted token
  file on a device whose Keystore doesn't have its key.
- **Schema unchanged** (still v3) — nothing in 6a needed a migration.
- **Caught on review, not by a compiler:** the sign-in failure message
  reusing `DomainError.Auth`'s "your session expired" text (wrong for a failed
  *sign-in*); a helper named `launch` shadowing `CoroutineScope.launch`;
  and the stale README claims that Phase 1 was current and no backend was
  needed.

## Phase 6b additions

- **Subscriptions** (`:feature:subscriptions`, `CreatorRepositoryImpl`): the
  Following tab (latest feed + channels) and Creator pages. The Subscribe
  button reflects the Room-backed `Creator.isSubscribed`, which the repository
  flips **only after the server accepted the change** — a failed request leaves
  the button as it was and says why, no optimistic lie to unwind.
  `replaceSubscriptions` runs in one transaction and also clears anything the
  server no longer lists, so unfollowing on another device is reflected.
- **One shared paging source.** `PageTokenPagingSource` (unit-tested) serves
  creator videos, the subscriptions feed, comments and search; Phase 2's
  search-only copy is gone. Network-only on purpose — these lists are only
  meaningful live — but the *videos* in them are now cached individually
  (`cacheVideos`), because Watch Later, playlists, history and downloads all
  join against the `videos` table. Before this, "Save to Watch Later" on a
  search result saved a row that never displayed until you opened the video.
- **Comments** (`CommentRepository`, `CommentItem`): paged, posted by signed-in
  users, validated twice (composer + repository; `normalizeComment` is tested).
  "Comments turned off" is a `403` the UI shows as a state, not a failure to
  retry. The draft survives rotation and is cleared only on a successful post.
- **Account-gated actions have one rule:** Like, Subscribe, comment and
  add-to-playlist take a signed-out user to sign-in instead of doing nothing.
  Watch Later, history, downloads and playback stay fully anonymous.
- **Like is real now.** Phases 1–5 flipped a local flag and never contacted the
  server, so the next refresh silently reset it. `setLiked` now calls
  `PUT/DELETE /videos/{id}/like` first and the screen rolls back its optimistic
  update on failure.
- **Playlists are usable.** Phase 3 let you create playlists but nothing could
  add a video to one or delete one — the repository methods existed with no UI.
  Watch now has "Playlist" (a picker, fed only while open so merely watching
  never requests playlists) and the playlist screen has a confirmed delete.
- **Notifications** (Section 38): channels registered at startup
  (`NotificationChannels`, `:core:common`); downloads run as a foreground
  service with a live progress notification and end with a completed/failed one;
  a setting turns them off and a row opens the system's per-category page.
  The notification's tap target is a deep link — which exposed that deep links
  had never worked at all: the manifest declared the intent filters but no
  destination handled them, so Phase 2's share links opened the app and went
  nowhere. `Watch` now declares `navDeepLink`s and `MainActivity.onNewIntent`
  hands warm-start links to the NavController (unverified on a device: check
  it doesn't double-navigate).

### New-upload notifications — not built (Section 62)

* **Requested:** "new upload" / "subscribed creator update" notifications.
* **Why not:** they need something to tell the phone a video was published
  while the app isn't running — a push service (FCM/APNs-style), which needs a
  Firebase project and `google-services.json`, plus a backend that sends. None
  of that exists here, and fabricating it would be a notification that never
  fires. Polling instead (WorkManager periodic) was rejected: Android's
  15-minute floor makes it neither timely nor cheap, and Rule 12 says not to
  poll when an event can drive it.
* **Supported alternative:** the receiving half is ready — channels, the
  settings plumbing, and the deep-link tap target. Add a messaging service that
  turns a data message into a notification on a new `NEW_UPLOADS` channel.
* **Not registered meanwhile**: an unused channel would just be a dead switch
  in system settings.

### Latent Phase 1 build-breakers found by auditing resources

Both would have failed the very first build, and no earlier review caught them:
`android:icon="@mipmap/ic_launcher"` pointed at resources that didn't exist
(an original adaptive icon now does, with a layered fallback for API 24–25),
and the window theme's parent was `Theme.Material3.DayNight.NoActionBar`, an
XML theme from a Material Components library this Compose-only project never
depended on (now a framework parent, with a dark twin so there's no white
flash). Lesson kept: grep what the manifest *references*, not just what the
Kotlin imports.

### Caught on review rather than by a compiler (Phase 6b)

A local `val creator = creator.value` shadowing the property it reads; a Profile
blurb promising history sync that doesn't exist; and my own first check that
reported all 16 module dependencies "missing" (the bug was in the check — it
had stripped the leading colon — and I verified the real answer before trusting
either).

## Phase 7 — release engineering, hardening, and what it found

Phase 7 set out to add tests, CI, release config and accessibility. Writing a MockWebServer
test for the network layer meant reading it properly for the first time since Phase 1, and the
phase became mostly a list of defects in code that earlier phases had called reviewed.

### Defects found in Phase 1 code

1. **Every non-2xx response would have crashed the app.** `ResponseValidationInterceptor`
   throws `ApiException` from inside an OkHttp interceptor, and `ApiException` extended
   `Exception`. Retrofit's `suspend` functions use `enqueue()`; OkHttp lets only
   `IOException`s escape an interceptor and re-throws anything else on its dispatcher thread —
   an uncaught exception, i.e. a process crash. Fix: `ApiException : IOException`.
   `toDomainError` already tested for `ApiException` *before* `IOException`, so HTTP errors
   don't turn into "No internet connection" — a test now pins that order.
2. **Concurrent 401s signed the user out.** No lock around refresh: with single-use refresh
   tokens the first call wins and the rest are refused, and a refused refresh cleared the session.
3. **Brief offline signed the user out.** Any refresh failure became `null`, and `null`
   cleared the session. Now a three-valued `RefreshResult`: only an explicit rejection ends it.
4. **Refresh could deadlock.** It shared the main client, so (a) a 401 on the refresh recursed
   into the authenticator and (b) with OkHttp's default of 5 concurrent requests per host,
   five requests parked in the authenticator left no slot for the refresh they were waiting
   for. Refresh now has its own client and dispatcher (`RefreshApiService`), which also let me
   delete the `Provider<FlowreelApiService>` cycle-breaking workaround.
5. **A broken endpoint in the contract** (`recordHistory` took `Map<String, Any>`, which
   kotlinx.serialization cannot encode). Unused, so latent; removed.

### Build-breakers found by auditing what the build *references*

* **No Gradle wrapper at all**, though every doc said `./gradlew`. Fetched from Gradle's own
  repository; the jar is validated by CI.
* **KSP `2.2.21-2.0.2` does not exist.** Found by checking the catalog against GitHub tags;
  the newest tied to Kotlin 2.2.21 is `…-2.0.5`.
* **A false comment**: `core/database/build.gradle.kts` said Room schemas were committed. They
  aren't (they only exist after a build), so migration tests can't run yet. CI now fails if
  generated schemas aren't committed.

### Accessibility
See `ACCESSIBILITY.md`. Headline: the theme overrode 7 of ~30 colour roles and left the rest to
Material's unverifiable defaults, including a provably failing pairing; every role is now
explicit and under a unit test. 9 TalkBack defects were fixed by reading (none verified on a device).

### Release engineering
Signing from git-ignored properties or env vars; endpoints injectable via `-P` properties with a
guard that stops a release build pointing at the placeholders; lint as a gate; R8 exercised in CI;
debug-only cleartext/proxy config in the debug source set; dependabot; and a CI job order that
puts the second-long static checks ahead of the hour-long build.

### Analytics and crash seam
`Analytics`/`CrashReporter` with no-op release bindings and a debug logger. The event type is
shaped so PII has nowhere to go. Three call sites: screen views (route *templates*), sign-in and
download outcomes.

### The tooling itself had bugs
`static_checks.py` first reported an unbalanced brace that wasn't one: its comment stripper
treated the `//` in `"https://…"` as a comment. A scanner replaced the regexes, and the script
gained a self-test that plants a fault per check. My first version-check script also reported
every module dependency "missing" because it stripped a leading colon. Both were caught because
the result contradicted an earlier one and I checked which was wrong, rather than picking the
convenient answer.

### Mistakes in my own docs, caught by checking them
`PERFORMANCE.md` first said progress is written every 5 s; the code says 10 s. Claims in docs are
now verified against the code before they're kept.

## Demo mode (added after the first run on a device)

The first screenshot from a real run showed Home failing with "No internet connection": the app
was calling `api.flowreel.example.com`, a placeholder host, and no backend exists. That is not a
bug to fix in the feed — it is the missing half of the system.

- **An in-process backend, not a UI mock.** `DemoBackendInterceptor` is the *last* application
  interceptor, so it stands in for the network: the auth header is attached above it, and a 404 from
  it still becomes an `ApiException` above it. It answers with the same DTO classes the client parses,
  so demo mode exercises the real parsing, mapping, `RemoteMediator` and paging code.
- **Guaranteed playback comes from the APK, not from URLs.** The remote sample URLs could not be
  verified (the build environment couldn't reach those hosts), so three short original clips are
  bundled as assets (`asset:///demo/clip_N.mp4`) and always play. Remote samples are probed on the
  device (a 1-byte ranged GET, in parallel, bounded) and left out of the feed if they don't answer;
  if *nothing* answers (offline) the feed fails open rather than going empty.
- **Never confusable with real.** A banner, a Settings row with the CC BY credits, a Profile note that
  the account is fake, and a release build that refuses to build with demo mode on.
- **The message in the screenshot was wrong too.** "No internet connection" was shown for a failed DNS
  lookup on a device that was online. It now says "Couldn't connect. Check your internet connection and try again."
- **A blank avatar no longer asks Coil to load `""`** — it draws a neutral person-in-a-circle.
- **The checker had a bug again.** `static_checks.py` didn't understand `fun interface` and flagged a
  valid import; it was fixed in the checker, not the code — after confirming that was the cause.

Unverified: that Media3's default data source plays `asset:///` (it should), that Coil resolves
`file:///android_asset/` thumbnails, and every remote sample URL.

### Tracing the playback path (tap → picture) found four more defects

Demo mode is pointless if the player then fails, and the app had only ever been run as far as the
Home screen. Reading the path from a tapped video to the picture found, in code that predates
demo mode:

1. **Retry did nothing after a failed video.** `retryPlayback()` called `startPlaybackIfNeeded()`,
   whose first line was "return if this video is already the current media" — and a failed video
   still *is* the current media. Now `needsPlaybackStart(...)` treats `ERROR` as "needs starting".
2. **A failed video was a black rectangle.** The Watch screen only surfaced a failure to *fetch* the
   playback source; a failure *of the player* (`PlaybackState.error`) was never read, and Media3's
   `PlayerView` shows nothing for an error unless given a message provider. There is now an error
   panel with the message and Retry (no Retry when retrying cannot help).
3. **A failed connection to the playback service would crash, or hang for ever.** `future.get()` had
   no `try/catch`, and the waiting coroutines were never released. It is now caught, logged, and
   surfaced as an unrecoverable error.
4. **The cause of every failure was thrown away.** All errors became one vague sentence. They are now
   logged (`PlaybackManager`, with Media3's error-code name) and mapped to a message that tells a
   network failure from an unavailable file from an unsupported format.

Also: after an error Media3 drops to `IDLE`, which used to overwrite the `ERROR` state the screen
was about to react to.

## Phase 7C — verification (what a real compiler found)

The request was a full clean build, tests, an APK, and a device run. The environment had no Android SDK, no access to
Maven Central / Google Maven / the Gradle plugin portal, no KVM and no device, so those were impossible; the attempts and
their logs are in `verification/`. What *was* possible, was done, and it mattered:

- **A real compiler found a corrupted file that three phases of reviewing missed.** `DownloadsUiState.kt` had lost its
  first half, including its `package` line, during a sandbox recovery. Nothing could see it, because every earlier check
  looked for symbols used *without an import*, and none can notice a function that is called but defined nowhere.
  `:feature:downloads` could not have compiled. The file was reconstructed from its test, its call sites and `DOWNLOADS.md`.
- **The tool built to find that kind of bug missed it the first time.** `scripts/undefined_symbols.py` filtered out any
  name declared *anywhere*, and `progressFraction` was also a property elsewhere. Its self-test failed; it now judges a
  *call* only against function declarations.
- **Mining the compiler's errors for names the project never defines** (4,079 errors → 121 names, each reviewed) found no
  other missing definition. That is a net with holes (it cannot see a wrong signature or any library type), not a proof.
- **59 tests ran for real** (kotlinc 2.2.21, JUnit 4.13.2, Truth 0.39) and passed; 71 could not run. A test passing here
  against reconstructed code (`DownloadsUiStateTest`) is weak evidence, because that test was the specification.

What this changes: the README no longer says "nothing has been compiled" — a subset has — and it says plainly that no APK
exists and that no on-device behaviour has been verified. `scripts/verify_on_device.sh` exists so that the first machine
that has the Android SDK can produce the rest of the evidence in one run.

Later in Phase 7C, three more checks that need no Android toolchain, each with a self-test:

- **The compiler's *other* errors** (about 390 beyond "unresolved reference") were triaged by kind
  (`verification/compiler_error_triage.md`); all are cascades from unresolved library types. None is a project-only defect.
- **Room's SQL, in the real SQLite engine** (`scripts/room_sql_check.py`): 45 queries and 5 migration statements, all valid;
  the migration-built tables equal their entities column-by-column and index-by-index. Pure Python, so it also runs in CI.
- **Hilt's graph** (`scripts/hilt_graph_check.py`): 77 bindings, 145 dependencies, no missing or duplicate binding.

All three produced false alarms on their first runs, and every one was the checker's fault, not the project's: a regex that
could not see `.trimIndent()` (so it silently skipped the three statements that create tables), one that required `fun`
straight after the annotations (so `abstract fun` bindings vanished), and one that needed an explicit return type (so 7
DAO providers looked missing). Each was proven to be the checker by reading the code in question, then fixed, then given a
self-test. Treat a clean result from any of them as "this class of mistake is absent", never as "the build will succeed".

One more class of first-build failure was checked statically (`scripts/build_config_check.py`): a misspelt `libs.` alias, a manifest component without `android:exported` (which stops installation on Android 12+), and a dangling resource reference. None was found; the check scanned 315 alias references, 4 components and 15 resource references, and each part has a self-test.

The device part of the verification was split out as `scripts/device_smoke.sh` so one script serves both a developer's machine and a new CI `emulator-smoke` job; CI also now keeps the debug APK as an artifact. Neither has run: the smoke script's logic was exercised against a fake `adb` only.


## Phase 7D — bug fixes, and what changed structurally

* **Retry** (`VideoLoadController`): the Watch screen's error Retry was wired to `onBackClick`. Loading is now a small pure class
  that owns Loading → Success | Error and the rule "at most one load at a time"; `WatchViewModel.retryLoad()` delegates to it.
* **PiP ownership** (`PipSupport.claim/release`): eligibility belongs to the resumed Watch screen; `release` is a no-op for anyone
  else, so a popped screen's late `onCleared()` cannot switch PiP off for the one beneath it. The screen claims on resume and
  releases on pause via `LifecycleResumeEffect`.
* **Fullscreen**: the same `PlayerSurface` is laid out over the whole window (one player, one `PlayerView`); state lives in the
  ViewModel (`FullscreenModel`) so it survives rotation; Back leaves fullscreen first; system bars are hidden and always restored
  (`FullscreenSystemBarsEffect`). The button is ours, not Media3's, so its icon always matches the real state.
* **Demo network**: probing moved out of the interceptor into pure classes (`ProbeEvaluator`, `ProbeCache`, `StreamResolver`) that
  can be tested without a network. Reachable and Range-capable are separate facts; probes run in the background with a bounded
  first wait; unreachable remote samples are never listed (no more "fail open"); playback and downloads re-validate at that moment.
* **Downloads**: `DownloadSizes` (pure) handles an unknown content length (OkHttp reports `-1`); the worker treats a stream that
  ends short of its announced length as a failed attempt; `pause()` no longer overwrites a finished download.
* **Backend configuration**: `BackendConfig` (`:core:common`) holds the rules; `app/build.gradle.kts` validates the same rules at
  build time and the app checks again at startup. Demo mode turns on only for a reserved *host*, never for a substring of the URL.
* **Verification scripts** share `scripts/_toolchain.py` and one exit-code protocol (0 PASS, 1 FAIL, 2 SKIPPED, 3 PARTIAL).

### What was *not* verified in 7D
No Gradle build, no KSP/Hilt/Room processing, no lint, no APK, no emulator or device run. Every Android-side change above is
unverified until a real build runs; the JVM tests cover the pure logic those changes were extracted into.
