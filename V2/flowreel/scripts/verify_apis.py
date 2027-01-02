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
        ("Media3 Tracks.Group (type, length, isTrackSupported, getTrackFormat)", "androidx/media", media3, ["libraries/common/src/main/java/androidx/media3/common/Tracks.java"],
         [r"int getType\(\)", r"public final int length", r"boolean isTrackSupported\(int", r"Format getTrackFormat\(int"], "MediaControllerPlaybackManager.kt (quality)"),
        ("Media3 TrackSelectionParameters (maxVideoHeight, setMaxVideoSize, clearVideoSizeConstraints)", "androidx/media", media3, ["libraries/common/src/main/java/androidx/media3/common/TrackSelectionParameters.java"],
         [r"public final int maxVideoHeight", r"Builder setMaxVideoSize\(int", r"Builder clearVideoSizeConstraints\(\)", r"buildUpon\(\)"], "MediaControllerPlaybackManager.kt (quality)"),
        ("Media3 Player (track callbacks and track-selection parameters)", "androidx/media", media3, ["libraries/common/src/main/java/androidx/media3/common/Player.java"],
         [r"void onTracksChanged\(Tracks", r"void onTrackSelectionParametersChanged\(", r"void setTrackSelectionParameters\(", r"TrackSelectionParameters getTrackSelectionParameters\(\)"], "MediaControllerPlaybackManager.kt (quality)"),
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


MEDIA3_MODULES = {"common", "session", "ui", "exoplayer", "datasource", "transformer", "database", "extractor", "decoder"}


def referenced_media3_constants(root):
    """{(package, class): {constant: first file that uses it}} for every `SomeClass.SOME_CONSTANT` where SomeClass is imported from androidx.media3."""
    refs = {}
    for p in sorted(root.rglob("*.kt")):
        if "/build/" in p.as_posix():
            continue
        text = p.read_text()
        imported = {m.group(2): m.group(1) for m in re.finditer(r"^import androidx\.media3\.([\w.]+)\.([A-Z]\w+)\s*$", text, re.M)}
        for m in re.finditer(r"(?<![\w.])([A-Z]\w*)\.([A-Z][A-Z0-9_]{3,})\b", text):
            if m.group(1) in imported:
                refs.setdefault((imported[m.group(1)], m.group(1)), {}).setdefault(m.group(2), p.relative_to(root).as_posix())
    return refs


def missing_media3_constants(refs, read_source):
    """(found, missing, unread). `read_source(package, class)` returns the library's source text or None. A constant counts as present if its name appears in that source."""
    found, missing, unread = 0, [], []
    for (pkg, cls), consts in sorted(refs.items()):
        src = read_source(pkg, cls)
        if src is None:
            unread.append(f"{pkg}.{cls}")
            continue
        for const, where in sorted(consts.items()):
            if re.search(rf"\b{re.escape(const)}\b", src):
                found += 1
            else:
                missing.append((f"{cls}.{const}", where))
    return found, missing, unread


def read_media3_source(pkg, cls):
    top = pkg.split(".")[0]
    if top not in MEDIA3_MODULES:
        return None
    path = f"libraries/{top}/src/main/java/androidx/media3/{pkg.replace('.', '/')}/{cls}.java"
    return fetch(RAW.format(repo="androidx/media", ref=catalog_version("media3"), path=path)) or None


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
    # Every Media3 constant the project's own code references (e.g. PlaybackException.ERROR_CODE_*), read from Media3's source at the PINNED tag.
    c_found, c_missing, c_unread = missing_media3_constants(referenced_media3_constants(ROOT), read_media3_source)
    for name, where in c_missing:
        print(f"MISSING  [EXACT] Media3 constant {name} is not in Media3 {catalog_version('media3')}  (used in {where})")
    print(f"Media3 constants referenced by the project: {c_found} found, {len(c_missing)} missing, {len(c_unread)} classes unreadable {c_unread or ''}")
    unread += len(c_unread)
    missing += len(c_missing)
    if missing:
        return tc.result(tc.FAIL, f"{missing} API(s) not found in the library's source")
    if unread or found_main:
        return tc.result(tc.PARTIAL, f"{found_exact} found at the pinned version, {found_main} found only on the library's main branch, {unread} not readable")
    return tc.result(tc.PASS, f"all {found_exact} found in the source at the pinned version")


def self_test():
    """The constant check against a made-up library source: present, missing, and unreadable must each be told apart."""
    import tempfile
    root = pathlib.Path(tempfile.mkdtemp())
    (root / "A.kt").write_text("import androidx.media3.common.PlaybackException\nval a = PlaybackException.ERROR_CODE_REAL\nval b = PlaybackException.ERROR_CODE_TYPO\n"
                               "import androidx.media3.common.Player\nval c = Player.STATE_READY\nimport androidx.media3.ui.Mystery\nval d = Mystery.SOME_CONSTANT\n")
    src = {("common", "PlaybackException"): "public static final int ERROR_CODE_REAL = 1;", ("common", "Player"): "int STATE_READY = 3;"}
    found, missing, unread = missing_media3_constants(referenced_media3_constants(root), lambda pkg, cls: src.get((pkg, cls)))
    checks = [("a constant present in the source is found", found == 2), ("a misspelt constant is reported as missing", [m[0] for m in missing] == ["PlaybackException.ERROR_CODE_TYPO"]),
              ("a class whose source cannot be read is reported as unreadable, not as a pass", unread == ["ui.Mystery"])]
    ok = True
    for label, good in checks:
        print(f"{'ok  ' if good else 'FAIL'}  self-test: {label}")
        ok &= good
    return tc.result(tc.PASS if ok else tc.FAIL, "the script's own self-test (offline)")


if __name__ == "__main__":
    sys.exit(tc.guarded(self_test if "--self-test" in sys.argv else main))
