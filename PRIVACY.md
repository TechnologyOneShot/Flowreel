# Privacy

What this app stores and sends, as the code stands today. It is documentation
of behavior, not a legal privacy policy — you will need one of those.

## Stored on the device

| What | Where | Leaves the device? |
|---|---|---|
| Watch history, resume positions | Room | **No** — local only |
| Search history | Room | No |
| Watch later | Room | No |
| Cached video / creator / playlist metadata | Room | Fetched from the backend; not sent back |
| Downloaded videos | app-private storage | No |
| Settings (theme, autoplay, Wi-Fi-only, notifications) | DataStore | No |
| Sign-in session (tokens) | `EncryptedSharedPreferences`, Keystore-backed | Access token is sent to the backend on API calls |
| Thumbnails | Coil disk cache | No |

Shared preferences and downloads are excluded from Android backup and
device-to-device transfer (see `SECURITY.md`). Uninstalling removes everything.

## Sent to servers

* **Your backend**: the requests that make the app work (feed, search terms,
  video ids, subscriptions, comments you post, likes). When signed in they
  carry your account's access token.
* **Your identity provider**: sees you sign in. The app never sees your password.
* **Hosts of the media and images** the backend points at (stream CDN, thumbnail
  CDN, signed download URLs) see your IP address and what you request from them.
  Download requests deliberately carry no account token.

## What is *not* collected

No analytics SDK, no crash reporter, no ad SDK, no advertising ID, no location,
no contacts, no device identifiers.

A vendor-neutral seam exists for adding analytics or crash reporting later
(`Analytics`, `CrashReporter` in `:core:common`). **Release builds bind no-ops, so
nothing is sent.** Debug builds log to logcat what *would* be recorded, so it can be
reviewed by eye. The event type is deliberately narrow — a route *template*
(`watch/{videoId}`, never a real id) and success/failure flags — so there is nowhere to
put a video id, user id, search text or comment. The three events wired today are screen
views, sign-in outcome and download outcome. If you add a vendor, this file must list
exactly what it sends, in the same change.

## Demo mode

While no backend is configured (see `DEMO.md`) the app contacts **no Flowreel server and no identity
provider**. It does contact the public hosts of the sample media — `commondatastorage.googleapis.com`,
`storage.googleapis.com` and `download.blender.org` — for thumbnails, video, and a 1-byte reachability
check per sample. Those hosts see your IP address and which files are requested. "Signing in" stores a
fake token (`demo-access-token`) that identifies no one. Release builds refuse to build in this mode.

## Controls available today

* **Settings → Clear watch history / Clear search history.**
* **Profile → Sign out.** Removes the session from the device.
* Delete individual downloads, playlists, Watch later entries, and history entries.
* **Notifications** can be turned off per category in system settings (Settings
  has a row that opens them).

## Gaps

* **History is not synced** even when signed in, so it cannot follow you to a
  new device — and, equally, none of it exists on a server to delete.
* **No in-app "delete my account / my server-side data" flow.** Likes, comments,
  subscriptions and playlists live on the backend; deleting them is a backend
  and policy job this app does not yet expose.
* There is no consent screen because there is nothing yet that needs consent;
  that changes the moment analytics or crash reporting is added.
