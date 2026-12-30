> **Update:** with no real backend, the app now defaults to **open content** (real videos from PeerTube and the Internet Archive,
> read-only; see BACKEND.md section 0). Everything below describes the built-in sample catalog, which is still available with
> `-Pflowreel.contentSource=demo`.

# Demo mode

**What it is.** There is no Flowreel backend yet, so a build that points at the placeholder
`api.flowreel.example.com` can only ever show "couldn't connect". Demo mode makes the app answer
its *own* API calls in-process with built-in sample content, so you can browse, search, watch,
follow, comment, build playlists and try downloads without any server.

**When it's on.** Automatically, while `API_BASE_URL` still contains `example.com`. Force it with
`-Pflowreel.demo=true` or `-Pflowreel.demo=false`. A real backend turns it off:

```bash
./gradlew :app:installDebug -Pflowreel.apiBaseUrl=https://api.yourhost.com/v1/ -Pflowreel.oidcIssuerUrl=https://auth.yourhost.com/
# (a local server from the emulator:  -Pflowreel.apiBaseUrl=http://10.0.2.2:8080/v1/  — debug builds allow that)
```

A visible **"Demo mode"** banner sits under the Home toolbar, Settings has a "Demo mode" row with the
media credits, and Profile says the account is fake. A **release build refuses to build with demo
mode on** (`verifyReleaseConfig`).

## What you get

| | |
|---|---|
| **3 bundled clips** | Original 15-second videos (test pattern, Mandelbrot zoom, colour bars) with audio, generated with ffmpeg and stored in the APK (`app/src/main/assets/demo/`). They play with **no network at all**. |
| **13 public samples** | The Blender Foundation's open movies (CC BY) and the developer sample clips Android/ExoPlayer demos commonly use, streamed from their public hosts. |
| **Everything else** | Feed with categories and paging, related videos, search and suggestions, creators, comments, likes, follows, the subscription feed, playlists, download authorization. State is in memory and resets when the app process dies. |
| **"Sign in"** | Creates a fake "Demo User" session; the demo backend accepts *any* bearer token. Nothing real is involved. |

It answers with the **same DTO classes** the real client parses, so it exercises the real parsing,
mapping, caching and paging code — not a separate UI mock.

## How "any video plays without error" is handled — and what can't be promised

The remote sample URLs **could not be verified when this was written** (the build environment had no
access to those hosts), so none is trusted blindly:

1. **The 3 bundled clips never touch the network, and are always listed.** If one of them doesn't play, the problem is
   the player or the device, not connectivity. Start there when debugging.
2. **Remote samples are checked on your device, in the background.** A 1-byte ranged request (`Range: bytes=0-0`) is sent to
   each candidate URL, with hard timeouts (connect 3 s, read 3 s, whole call 5 s), never on the main thread. A video is
   **listed only after one of its URLs has answered**; one that hasn't answered yet, or that failed, is **left out** — it is
   never shown as playable. The first feed waits for the probes at most ~1.5 s, so a slow or dead host cannot stall it; a
   sample that answers later appears on the next refresh. Answers are cached (a success for 10 minutes, a failure for 45
   seconds, so a recovered host returns soon without being hammered), and a video already being probed is not probed again.
3. **Offline?** Then nothing answers and the feed shows **exactly the 3 bundled clips** — it does not pretend the remote
   samples are playable. (Videos the feed cached while you were online can still appear from the local cache; opening one
   then fails with an honest error, below.)
4. **Reachable and seekable are separate facts.** The probe accepts only a status in the 2xx range that is not a text/JSON
   page; `206` with a valid `Content-Range` means the host honours Range, while `200` means it ignores Range. Such a host
   still *plays* (from the start), but is **not offered for download**, because downloads resume with Range.
5. **Playback re-checks the file at that moment.** If a host removed a video after it was listed, opening it returns an
   error ("This sample video can't be reached right now") with Retry, instead of handing the player a dead URL. A failed
   probe, or a probe that throws, only leaves that sample out; it never crashes the feed.

So: a bundled clip should always play; a listed remote sample should play if its host stays up; a host
changing or removing a file *after* the probe can still produce a playback error. If you add your own
samples, put them in `DemoCatalog.kt` with more than one mirror where you can.

## Limits

* The remote hosts see your IP address and the file requests (see `PRIVACY.md`).
* Demo categories are arbitrary — they exist so every Home chip has something under it.
* Durations and view counts of remote samples are approximate; the player reads the real duration.
* Likes, follows, comments and playlists reset on process death.
* Local clips can't be downloaded (they're already on the device); downloads work for remote samples
  and exercise the real download worker, with no checksum (none is published).
* Thumbnails of bundled clips load from `file:///android_asset/…`; if your Coil setup doesn't resolve
  that scheme, those three show no thumbnail but still play.
* Not verified on a device: see the README's verification status.

## If something doesn't work

| Symptom | Likely cause |
|---|---|
| Home shows the banner but only the 3 bundled clips | The device can't reach the sample hosts (offline, a firewall, DNS), or the probes had not finished within ~1.5 s — pull to refresh. Try the browser on the device. |
| A video fails or won't play | The screen now says why (and offers **Retry**), and the real cause is logged in debug builds: `adb logcat -s PlaybackManager`. A *bundled* clip failing means the player, not the network. |
| Feed is empty | A bug — the feed always includes the bundled clips. Please report it with logcat. |
| "Couldn't connect" with the banner **absent** | Demo mode is off and the real backend isn't answering. |
