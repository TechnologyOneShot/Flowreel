# Connecting a real backend

**Flowreel does not ship a backend, and none has been verified.** Out of the box it runs in **demo mode** (DEMO.md): the app
answers its own API calls with built-in sample content, and everything you do in it — likes, follows, comments, playlists, the
"Demo User" account — is simulated in the app's memory and lost when it closes. **Nothing is saved on any server.** There is
no production URL in this repository and none should be invented: the default `api.flowreel.example.com` is a reserved
placeholder that can never answer.

This page lists exactly what has to be true to replace demo mode with a real service. It does not claim that any such
service exists or has been tested against the app.

## 0. Open content: real videos without a backend of your own

Until you have a backend, the app does not have to show only built-in samples. With no real backend configured, it reads **real videos
live from two free, open sources that need no API key**, and says so in a banner on Home and in Settings:

| Source | What it gives | How it is used |
|---|---|---|
| **PeerTube** (open, federated video servers) | trending, search (through Sepia Search), channels, comments, mp4 or HLS streams | the public REST API, read-only |
| **Internet Archive** | public-domain and Creative-Commons videos, search, details, mp4 files | its public search and metadata APIs, read-only; only items under a Creative Commons licence or in the public-domain collections are listed |

It is **read-only and honest about it**: liking, following and commenting on these videos is refused with a message (it would need an
account on the video's own server), the sign-in stays a simulated local account, and **downloads are not offered yet**. Background play and
picture-in-picture work, because they are plain streams without DRM or ads. Nothing is scraped, no private API is used, nothing is
blocked or bypassed.

* Choose the source at build time: `-Pflowreel.contentSource=open` (the default while there is no real backend) or `demo` (the built-in
  sample catalog). A build with a real `-Pflowreel.apiBaseUrl` uses neither.
* Limits to expect: the content is what these communities publish (independent creators, talks, public-domain films), not a
  mainstream catalogue; the servers are run by volunteers and can be slow or down, and PeerTube rate-limits its API.
* **Not verified from the build sandbox:** which PeerTube servers are reachable, Sepia Search's exact behaviour, and the Internet
  Archive query syntax were written from the services' documentation and could not be called from here. Judge them on a device.

## 1. What you supply

Three public, non-secret values, passed at build time (never commit secrets; see SECURITY.md):

| Gradle property | What it is | Rules (enforced at build time, and again at app start) |
|---|---|---|
| `-Pflowreel.apiBaseUrl` | Base URL of your REST API | `https`; must end with `/`; no query, fragment or credentials; a real host (not a reserved placeholder) |
| `-Pflowreel.oidcIssuerUrl` | Issuer of your OpenID Connect provider | `https`; the app discovers endpoints from `<issuer>/.well-known/openid-configuration` |
| `-Pflowreel.oidcClientId` | Client id of a **public** client registered with that provider | non-blank, no whitespace |

```
./gradlew :app:assembleRelease \
  -Pflowreel.apiBaseUrl=https://api.your-domain.tld/v1/ \
  -Pflowreel.oidcIssuerUrl=https://auth.your-domain.tld/ \
  -Pflowreel.oidcClientId=<your public client id>
```

`flowreel.demo` and `flowreel.allowPlaceholderUrls` accept only `true` or `false`; anything else fails the build.

## 2. How the build keeps demo data out of production

* Demo mode is **on only while the API host is a reserved placeholder** (`example.com`/`.org`/`.net` and their subdomains, and the
  `.example`, `.test`, `.invalid` TLDs). It is decided from the URL's *host*: a real host such as `api.myexample.company` is **not**
  mistaken for a placeholder (an earlier version tested for the text `example.com` anywhere in the URL, which would have silently
  switched such a build to fake data).
* `:app:assembleRelease` runs `verifyReleaseConfig` first and **refuses** to build when demo mode is on, when either URL is a
  placeholder, or when either URL is not `https`. CI's R8 check bypasses only the placeholder checks, explicitly, with
  `-Pflowreel.allowPlaceholderUrls=true`; the APK that produces is for checking minification, not for distribution.
* In a debug build, plain `http` is accepted only for `localhost`, `127.0.0.1` and `10.0.2.2` (the emulator's host machine).
* The app labels the mode everywhere it matters: a banner on Home, a **Backend** row in Settings (the host, or "Demo (built-in
  sample data)"), and a note on the sign-in screen that the demo account is fake.
* If configuration is invalid anyway, the app stops at start-up with the reason rather than failing inside Retrofit or serving
  fake data.

## 3. What your API must provide

The app calls these endpoints, relative to `apiBaseUrl` (generated from `FlowreelApiService.kt`; request/response shapes, error
format and pagination are in API.md):

| Method | Path | Client function |
|---|---|---|
| `GET` | `home/feed` | `getHomeFeed` |
| `GET` | `videos/{id}` | `getVideo` |
| `GET` | `videos/{id}/related` | `getRelatedVideos` |
| `GET` | `playback/{id}` | `getPlaybackSource` |
| `GET` | `search` | `search` |
| `GET` | `search/suggestions` | `getSearchSuggestions` |
| `GET` | `creators/{id}` | `getCreator` |
| `GET` | `creators/{id}/videos` | `getCreatorVideos` |
| `GET` | `subscriptions` | `getSubscriptions` |
| `POST` | `creators/{id}/subscription` | `subscribe` |
| `DELETE` | `creators/{id}/subscription` | `unsubscribe` |
| `GET` | `subscriptions/feed` | `getSubscriptionFeed` |
| `GET` | `videos/{id}/comments` | `getComments` |
| `POST` | `videos/{id}/comments` | `postComment` |
| `PUT` | `videos/{id}/like` | `likeVideo` |
| `DELETE` | `videos/{id}/like` | `unlikeVideo` |
| `GET` | `playlists` | `getPlaylists` |
| `POST` | `playlists` | `createPlaylist` |
| `POST` | `playlists/{id}/items` | `addPlaylistItem` |
| `DELETE` | `playlists/{id}` | `deletePlaylist` |
| `GET` | `downloads/{id}/authorization` | `getDownloadAuthorization` |
| `GET` | `auth/me` | `getCurrentUser` |
| `DELETE` | `auth/session` | `signOut` |

Token refresh uses a separate client and endpoint: `@POST("auth/refresh")`.

Things the app relies on that are easy to miss:

* **Per-video capability flags** (`streamOnly`, `backgroundPlaybackAllowed`, `pipAllowed`, `offlineAllowed`, `downloadToDeviceAllowed`,
  …). Background playback, PiP and downloads exist only for media you mark as allowed; the app never enables them on its own.
* **Playback source**: a `streamUrl` the player can open. If it is a signed or short-lived URL, the app asks again on Retry.
* **Downloads**: `downloads/{id}/authorization` returns whether a download is allowed and a signed URL. The download worker
  resumes with HTTP `Range`, so the media host must answer `Range: bytes=N-` with **206** and a valid `Content-Range`. A host that
  ignores Range still plays, but the app will not offer to download from it. A SHA-256 `checksum`, if given, is verified.
* **Errors**: non-2xx responses carry the JSON error body described in API.md; the client turns them into the messages users see.
* **TLS**: normal public certificates; there is no certificate pinning configured.

## 4. Before you ship

1. Register the OIDC public client with redirect URI `com.flowreel.app:/oauth2redirect` (it must match the manifest placeholder
   `appAuthRedirectScheme`). Use authorization-code flow with PKCE; no client secret is, or should be, in the app.
2. Provide a signing key through `keystore.properties` or the environment (RELEASE.md).
3. Build with the three properties above and confirm `verifyReleaseConfig` passes **without** `allowPlaceholderUrls`.
4. Exercise the real flows on a device (sign-in, token refresh, playback, a download and its resume). None of that has been run
   against any backend by this project; see VERIFICATION_REPORT.md for what has and has not been verified.
