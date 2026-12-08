# Backend API contract

This is the contract `FlowreelApiService` (`:core:network`) expects. No backend
exists in this repository; this document is what one must implement. Section 21
of the brief listed *suggested* endpoints — the ones marked **added** below are
additions made while building Phase 6b, called out so you can push back.

## Conventions

* **Base URL** `BuildConfig.API_BASE_URL`, `https` only (cleartext is refused
  app-wide). JSON, UTF-8. Unknown response fields are ignored.
* **Auth**: `Authorization: Bearer <access token>` on every request when
  signed in. A `401` makes the client try one refresh (`POST /auth/refresh`),
  retry once, and otherwise sign the user out. Endpoints marked *public* must
  work without a token — anonymous use is first-class.
* **Paging**: `?pageToken=<opaque>&pageSize=<n>` → `{ "items": [...], "nextPageToken": "..." | null }`.
  Forward-only; `nextPageToken: null` ends the list. Search is the one
  exception (`{ "videos": [...], "nextPageToken": ... }`).
* **Errors**: any non-2xx should carry `{ "code": "...", "message": "...", "retryAfterSeconds": 30 | null }`.
  The client reads that body, not headers (`Retry-After` is **not** read).

| HTTP | Client treats it as | User sees |
|---|---|---|
| 401 | session expired → refresh once, else signed out | sign-in prompt where relevant |
| 403 | permission (e.g. comments off, download denied) | the specific "turned off"/"not allowed" message |
| 404 | not found | "This content is unavailable." |
| 409 | conflict | generic error |
| 429 | quota, carries `retryAfterSeconds` | "Too many requests…" — **no automatic retry** |
| 5xx / timeout / no network | network | "No internet connection." / "timed out" |

## Capabilities are server-authoritative

Every `VideoDto` **must** carry a `capabilities` object — it is required, and a
response without it fails to parse rather than defaulting to "allowed":

```json
"capabilities": {
  "streamOnly": false,
  "backgroundPlaybackAllowed": true,
  "pipAllowed": true,
  "offlineAllowed": true,
  "downloadToDeviceAllowed": true,
  "captionsAvailable": true,
  "availableQualities": ["Q720P", "Q1080P"],
  "adsEnabled": false
}
```

These flags only decide what the UI offers. **The backend must enforce each one
independently** — a modified client can send any request.

## Endpoints

"Used" = a call site exists in the app today.

| Method & path | Auth | Used | Notes |
|---|---|---|---|
| `GET /home/feed?category=` | public | ✅ | paged videos; category is a `VideoCategory` name |
| `GET /videos/{id}` | public | ✅ | `VideoDto` |
| `GET /videos/{id}/related` | public | ✅ | plain list |
| `GET /playback/{id}` | public* | ✅ | stream URL, optional DRM license URL, MIME type, captions. *Backend decides who may be issued a URL.* |
| `GET /search?q=` | public | ✅ | `{ videos, nextPageToken }` |
| `GET /search/suggestions?q=` | public | ✅ | `{ suggestions: [...] }` |
| `GET /creators/{id}` | public | ✅ | `isSubscribed` is per-user |
| `GET /creators/{id}/videos` | public | ✅ | paged |
| `GET /subscriptions` | user | ✅ | creators the user follows |
| `GET /subscriptions/feed` | user | ✅ | **added** — paged latest uploads from followed creators (avoids N requests, one per creator) |
| `POST /creators/{id}/subscription` | user | ✅ | **added** — follow; empty body, `2xx` |
| `DELETE /creators/{id}/subscription` | user | ✅ | **added** — unfollow |
| `PUT /videos/{id}/like` | user | ✅ | **added** — Phase 1–5 only flipped a local flag and never told the server |
| `DELETE /videos/{id}/like` | user | ✅ | **added** |
| `GET /videos/{id}/comments` | public | ✅ | **added** — paged `CommentDto`. Return **`403`** if comments are off for this video; the UI shows "turned off", not an error |
| `POST /videos/{id}/comments` | user | ✅ | **added** — body `{ "text": "..." }`, returns the `CommentDto`. **Validate length/content server-side** (the app caps at 500 chars as a convenience only) |
| *(history)* | — | — | **No history endpoints are defined.** Watch history is local-only, so signing in does *not* sync it. (Two draft endpoints were removed: one took a `Map<String, Any>` body, which the JSON serializer cannot encode, so it would have failed on first use.) |
| `GET /playlists`, `POST /playlists` | user | ✅ | list / create `{ title, description }` |
| `POST /playlists/{id}/items` | user | ✅ | body `{ "videoId": "..." }` |
| `DELETE /playlists/{id}` | user | ✅ | **added** (Phase 3) |
| `GET /downloads/{id}/authorization` | user | ✅ | see below |
| `POST /auth/refresh` | — | ✅ | `{ refreshToken }` → `{ accessToken, refreshToken, expiresInSeconds }` |
| `GET /auth/me` | user | ✅ | `{ id, displayName, avatarUrl? }` |
| `DELETE /auth/session` | user | ✅ | sign-out; failure is ignored, local session is cleared regardless |

## Download authorization (Section 54)

```json
{
  "downloadAllowed": true,
  "maxQuality": "Q720P",
  "expiresAt": 1767225600000,
  "mimeType": "video/mp4",
  "checksum": "9f86d081884c7d659a2feaa0c55ad015a3bf4f1b2b0b822cd15d6c15b0f00a08",
  "signedDownloadUrl": "https://cdn.example.com/...?sig=...",
  "denialReason": null
}
```

* Short-lived `signedDownloadUrl`, `https`, **must support `Range` requests**
  (pause/resume depends on it) and be pre-authorized by its own parameters —
  the app deliberately does **not** send its bearer token to it.
* `checksum` is **SHA-256, lowercase hex** (an assumption — change
  `DownloadWorker.computeSha256` if yours differs).
* `fileName` is ignored; the app derives a safe name itself.
* `expiresAt` is when the *local copy* stops being playable (epoch millis), not
  when the URL expires. `null` = never.
* Downloads of DRM-protected content are not supported — don't grant them.

## Sign-in

The app does OAuth2 authorization-code + PKCE against `OIDC_ISSUER_URL`
(needs `/.well-known/openid-configuration`, an authorization endpoint, a token
endpoint, and a public client `OIDC_CLIENT_ID` with redirect URI
`com.flowreel.app:/oauth2redirect`; it requests `openid profile offline_access`
and **requires a refresh token**). Refresh then goes to `POST /auth/refresh`
above, made on a **separate HTTP client** that sends no `Authorization` header — see the contract
assumption and the refresh semantics in `SECURITY.md`. Answer a *rejected* refresh token with
`400`, `401` or `403` (the session ends); anything else (`429`, `5xx`) is treated as "couldn't
check" and the session is kept.
