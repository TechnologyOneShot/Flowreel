#!/usr/bin/env python3
"""
Checks that the external-library APIs the new Android code relies on actually exist, by reading the libraries' own
SOURCE on GitHub (raw.githubusercontent.com) - the one place those APIs can be checked from a machine that cannot
resolve Maven dependencies or compile Android code.

Two strengths of evidence, reported separately:
  EXACT   the source is read at the git tag of the version pinned in gradle/libs.versions.toml (Media3, OkHttp)
  MAIN    the source is read from the library's main branch (AndroidX publishes no per-library tags on GitHub), so this
          shows the API EXISTS in current AndroidX, not that it exists in the pinned version

A symbol is looked up as a regular expression in the source text; the check says nothing about overload resolution or
generic types. Exit: 0 only if every symbol was found at EXACT strength; 1 if a symbol is missing from source that WAS
read; 3 if something was found only at MAIN strength or a file could not be read; 2 if GitHub cannot be reached at all.

    python3 scripts/verify_apis.py
"""
import pathlib
import re
import sys
import urllib.error
import urllib.request

import _toolchain as tc

ROOT = pathlib.Path(__file__).resolve().parent.parent
RAW = "https://raw.githubusercontent.com/{repo}/{ref}/{path}"


def catalog_version(key):
    m = re.search(rf'^{key}\s*=\s*"([^"]+)"', (ROOT / "gradle/libs.versions.toml").read_text(), re.M)
    return m.group(1) if m else None


# (what, repo, ref-or-None for main, candidate paths, [regexes that must all match], used by[, note shown if unreadable])
def entries():
    media3, okhttp = catalog_version("media3"), catalog_version("okhttp")
    X = "androidx/androidx"
    return [
        ("Media3 PlayerView controller-visibility listener", "androidx/media", media3, ["libraries/ui/src/main/java/androidx/media3/ui/PlayerView.java"],
         [r"void setControllerVisibilityListener\(", r"interface ControllerVisibilityListener", r"void onVisibilityChanged\("], "core/ui PlayerSurface.kt"),
        ("OkHttp MockResponse.Builder (code, body, addHeader, headersDelay)", "square/okhttp", f"parent-{okhttp}",
         ["mockwebserver/src/main/kotlin/mockwebserver3/MockResponse.kt", "mockwebserver/src/commonJvmMain/kotlin/mockwebserver3/MockResponse.kt"],
         [r"fun code\(", r"fun body\(", r"fun addHeader\(", r"fun headersDelay\("], "HttpDemoProbeTest.kt"),
        ("OkHttp MockWebServer (start, close, takeRequest, url)", "square/okhttp", f"parent-{okhttp}",
         ["mockwebserver/src/main/kotlin/mockwebserver3/MockWebServer.kt", "mockwebserver/src/commonJvmMain/kotlin/mockwebserver3/MockWebServer.kt"],
         [r"fun start\(", r"fun close\(", r"fun takeRequest\(", r"fun url\("], "HttpDemoProbeTest.kt"),
        ("OkHttp client timeouts", "square/okhttp", f"parent-{okhttp}",
         ["okhttp/src/commonJvmAndroid/kotlin/okhttp3/OkHttpClient.kt", "okhttp/src/jvmMain/kotlin/okhttp3/OkHttpClient.kt", "okhttp/src/main/kotlin/okhttp3/OkHttpClient.kt"],
         [r"fun connectTimeout\(", r"fun readTimeout\(", r"fun callTimeout\("], "HttpDemoProbe.kt"),
        ("OkHttp Response.code and header()", "square/okhttp", f"parent-{okhttp}",
         ["okhttp/src/commonJvmAndroid/kotlin/okhttp3/Response.kt", "okhttp/src/jvmMain/kotlin/okhttp3/Response.kt", "okhttp/src/main/kotlin/okhttp3/Response.kt"],
         [r"val code: Int", r"fun header\("], "HttpDemoProbe.kt"),
        ("AndroidX WindowInsetsControllerCompat (hide, show, systemBarsBehavior)", X, None, ["core/core/src/main/java/androidx/core/view/WindowInsetsControllerCompat.java"],
         [r"public void hide\(", r"public void show\(", r"BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE", r"setSystemBarsBehavior\("], "FullscreenSystemBars.kt"),
        ("AndroidX WindowCompat.getInsetsController", X, None, ["core/core/src/main/java/androidx/core/view/WindowCompat.java"],
         [r"getInsetsController\("], "FullscreenSystemBars.kt"),
        ("AndroidX activity-compose BackHandler", X, None, ["activity/activity-compose/src/main/java/androidx/activity/compose/BackHandler.kt"],
         [r"fun BackHandler\(", r"enabled: Boolean", r"onBack: \(\) -> Unit"], "WatchScreen.kt"),
        ("AndroidX lifecycle-runtime-compose LifecycleResumeEffect + onPauseOrDispose", X, None,
         ["lifecycle/lifecycle-runtime-compose/src/commonMain/kotlin/androidx/lifecycle/compose/LifecycleEffect.kt",
          "lifecycle/lifecycle-runtime-compose/src/main/java/androidx/lifecycle/compose/LifecycleEffect.kt"],
         [r"fun LifecycleResumeEffect\(", r"fun onPauseOrDispose\("], "WatchScreen.kt"),
        ("AndroidX Room MigrationTestHelper", X, None,
         ["room/room-testing/src/main/java/androidx/room/testing/MigrationTestHelper.kt", "room/room-testing/src/androidMain/kotlin/androidx/room/testing/MigrationTestHelper.android.kt"],
         [r"class MigrationTestHelper", r"fun runMigrationsAndValidate\(", r"fun createDatabase\("], "FlowreelMigrationTest.kt",
         "Room 2.x source is no longer on androidx-main (only Room 3, a different library, is) and no 2.8.0 tag or release branch could be found, so this cannot be checked against the pinned version."),
        ("AndroidX Room Migration.startVersion / endVersion", X, None,
         ["room/room-runtime/src/commonMain/kotlin/androidx/room/migration/Migration.kt", "room/room-runtime/src/main/java/androidx/room/migration/Migration.kt"],
         [r"startVersion", r"endVersion"], "FlowreelMigrationTest.kt",
         "Room 2.x source is no longer on androidx-main (only Room 3, a different library, is) and no 2.8.0 tag or release branch could be found, so this cannot be checked against the pinned version."),
    ]


def fetch(url):
    try:
        with urllib.request.urlopen(urllib.request.Request(url, headers={"User-Agent": "flowreel-verify"}), timeout=30) as r:
            return r.read().decode("utf-8", "replace")
    except urllib.error.HTTPError as e:
        return None if e.code == 404 else ""        # 404 = no such file; anything else = could not read
    except (urllib.error.URLError, OSError):
        return ""


def main():
    found_exact = found_main = missing = unread = 0
    reached = False
    for what, repo, ref, paths, patterns, used_by, *note in entries():
        strength = "EXACT" if ref else "MAIN "
        for path in paths:
            text = fetch(RAW.format(repo=repo, ref=ref or "androidx-main" if repo == "androidx/androidx" else ref or "master", path=path))
            if text:
                break
        if not text:
            print(f"UNREAD   [{strength}] {what}  - no candidate source file could be read ({repo} @ {ref or 'main'})" + (f"\n           note: {note[0]}" if note else ""))
            unread += 1
            continue
        reached = True
        absent = [p for p in patterns if not re.search(p, text)]
        if absent:
            print(f"MISSING  [{strength}] {what}  - not in the source: {absent}   (used by {used_by})")
            missing += 1
        else:
            print(f"found    [{strength}] {what}   (used by {used_by})")
            found_exact, found_main = found_exact + (strength == "EXACT"), found_main + (strength != "EXACT")
    if not reached:
        raise tc.Skipped("GitHub could not be reached, so no API was checked.")
    if missing:
        return tc.result(tc.FAIL, f"{missing} API(s) not found in the library's source")
    if unread or found_main:
        return tc.result(tc.PARTIAL, f"{found_exact} found at the pinned version, {found_main} found only on the library's main branch, {unread} not readable")
    return tc.result(tc.PASS, f"all {found_exact} found in the source at the pinned version")


if __name__ == "__main__":
    sys.exit(tc.guarded(main))
