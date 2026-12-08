# Downloads and offline playback

## The security model (Section 54)

The client never decides that a download is allowed. The only path that
creates a download is:

```
DownloadRepository.requestDownload(videoId)
  1. GET /downloads/{id}/authorization        ← backend authenticates, checks
                                                entitlement + media policy
  2. downloadAllowed == false or no signedDownloadUrl
        → DomainError.Permission("Download is not allowed for this video.")
  3. downloadAllowed == true
        → Room row (QUEUED) + DownloadWorker enqueued with the signed URL
  4. DownloadWorker streams the bytes, verifies the checksum, marks COMPLETED
```

The Watch screen's Download button is enabled only when the backend set
`downloadToDeviceAllowed` on the video — and even then clicking it only asks
the backend; a denial is shown to the user, never swallowed. There is no
repository method that starts a transfer from a client-supplied URL.

**The download HTTP client is deliberately not the API client.** The signed
URL is pre-authorized by its own query parameters. `:core:network`'s client
attaches the app's bearer token to every request; sending that to a CDN host
would leak the session token to a party that should never see it. So
`:core:download` has its own plain `OkHttpClient` (`@DownloadHttpClient`) with
no interceptors, and no dependency on `:core:network` at all.

## Module layout

| Piece | Where | Job |
|---|---|---|
| `DownloadRepositoryImpl` | `:core:data` | Authorization, enqueue/cancel work, keep Room in sync |
| `DownloadWorker` | `:core:download` | Stream bytes, Range-resume, checksum, progress |
| `DownloadFiles` / `FilenameSanitizer` | `:core:download` | Where files live; safe deterministic names |
| `DownloadsScreen` + VM | `:feature:downloads` | List, progress, pause/resume/retry/cancel/delete, storage, Wi-Fi-only |
| `WatchViewModel` | `:feature:watch` | Prefers a usable local copy over a network fetch |

## States (Section 30)

`QUEUED → DOWNLOADING → COMPLETED`, plus `PAUSED`, `FAILED`, `EXPIRED`,
`CANCELED`. Which row actions each state offers is one pure function
(`DownloadState.availableActions()`), unit-tested, so the UI can't offer
"Pause" on a finished download.

* **Pause** cancels the WorkManager job and keeps the bytes on disk.
  `DownloadRepositoryImpl.pause()` is the *only* writer of `PAUSED` — an
  earlier draft had the worker write it too, which raced.
* **Resume / Retry** always re-authorizes first (signed URLs are
  short-lived, and a download may have been revoked), then re-enqueues; the
  worker continues with an HTTP `Range` request from the file's *actual*
  current length, never a passed-in offset. A `416` on a non-empty file means
  the bytes already cover the resource and goes straight to checksum
  verification.
* **Expired**: an `EXPIRED` file is deleted and re-downloaded from scratch.
  Expiry is detected lazily, the moment playback is requested
  (`getUsableLocalDownload`), not by a background sweep.

## Storage decisions (Section 14)

* **App-private external storage** (`getExternalFilesDir(DIRECTORY_MOVIES)`),
  not shared Downloads/MediaStore: this is licensed content, so it shouldn't
  appear in other apps or the gallery, it needs **no storage permission** on
  any supported Android version, and it's removed on uninstall. Falls back to
  internal storage if external is unavailable.
* **Filenames are derived, never trusted.** `FilenameSanitizer` builds
  `Creator - Title.ext` from the video's own metadata — path traversal,
  reserved characters and over-long names are stripped. The server's raw
  `fileName` is deliberately ignored. The name is deterministic, which is
  what lets resume, cancel and delete find the same file again (an earlier
  draft looked it up via `localFileUri`, which isn't written until a
  download *completes*, so cancelling an in-progress download would have
  orphaned its partial file).
* Disk space is checked before starting (100 MB headroom). A completed row
  whose file has vanished is detected and marked `FAILED`, not played.
* Checksum: the worker verifies **SHA-256 (hex)** against the authorization's
  `checksum`. That algorithm is an assumption about the backend contract —
  confirm it before shipping. A mismatch deletes the file and fails the job.

## Offline playback (Section 67)

`WatchViewModel` asks `getUsableLocalDownload(videoId)` before fetching a
stream: if a completed, non-expired, still-present file exists it plays that
unconditionally — not only when offline — because it's instant, free, and
already verified.

## Notifications (Section 38, Phase 6b)

With **Settings → Download notifications** on (the default), a download shows a
live progress notification (channel "Download progress", low importance, ~1
update/second) and ends with a "Download complete" or "Download failed"
notification (channel "Download results"). Tapping *complete* opens the video —
which, being downloaded, plays offline. The setting is read when a download is
enqueued, so it applies to new and resumed downloads, like Wi-Fi-only.
Notification text is the video's title only. If the OS-level notification
permission is denied, nothing is posted and nothing breaks.

## Retries (Section 67: "no endless retry loops")

Transient failures re-queue with WorkManager backoff, **at most 5 attempts**,
then the download shows `FAILED` and waits for the user.

## What this phase does NOT do — read before shipping

* **No DRM-protected downloads.** Offline Widevine licensing
  (`OfflineLicenseHelper`, license renewal) is substantial work that isn't
  here. `toPlaybackSource` sets `drmLicenseUrl = null`; the backend is expected
  to only grant `downloadToDeviceAllowed` for content that doesn't need it.
* **The live progress notification is best-effort.** Downloads promote
  themselves to a foreground service (`setForeground`) so Android doesn't cut
  off a long transfer, but on Android 12+ starting one from the background can
  be refused. When it is, the worker carries on without the notification — the
  transfer never depends on it, and it's resumable if Android stops it anyway.
  Untested on a device: Android 14's foreground-service-type rules are exactly
  the sort of thing to check first.
* **No offline captions** — caption tracks aren't downloaded with the video.
* **No background expiry sweep or auto-cleanup setting** (Section 30's
  "automatic cleanup") — expiry is lazy; Settings is Phase 6.
* **Deleting a download that is currently playing** isn't guarded.
* "Available storage" is the free space of the whole volume, not a quota.
* The **Wi-Fi-only** switch applies to newly requested and resumed
  downloads; WorkManager fixes constraints when work is enqueued.
