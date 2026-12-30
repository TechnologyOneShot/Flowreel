#!/usr/bin/env python3
"""
Check that the version-catalog entries that live on GitHub actually exist.

Why: the catalog was written without network access to a Maven repository, and
one pinned version (KSP 2.2.21-2.0.2) turned out not to exist — which would have
failed the very first Gradle sync. A GitHub *tag page* returns 200 for a real
version and 404 for an invented one, and needs no API token or quota.

Limits, stated plainly: this only covers libraries whose releases are tagged on
github.com. AndroidX (Compose BOM, Room, Lifecycle, Navigation, Paging, Work,
DataStore, ...), the Android Gradle Plugin and security-crypto are published on
Google's Maven only and are listed as UNVERIFIED — check those in Android Studio's
version-catalog inspections or at https://maven.google.com.

    python3 scripts/verify_versions.py        # needs network. exit 1 = a tag is missing, 2 = nothing could be checked, 3 = partial (always, for the AndroidX entries)
"""
import pathlib
import re
import sys
import urllib.error
import urllib.request

import _toolchain as tc

CATALOG = pathlib.Path(__file__).resolve().parent.parent / "gradle" / "libs.versions.toml"

# (catalog key, GitHub repo, candidate tag templates — repos disagree on prefixes)
CHECKS = [
    ("okhttp", "square/okhttp", ["parent-{v}", "{v}"]),
    ("retrofit", "square/retrofit", ["parent-{v}", "{v}"]),
    ("coil", "coil-kt/coil", ["{v}"]),
    ("appauth", "openid/AppAuth-Android", ["{v}"]),
    ("kotlin", "JetBrains/kotlin", ["v{v}"]),
    ("ksp", "google/ksp", ["{v}"]),
    ("mockk", "mockk/mockk", ["v{v}", "{v}"]),
    ("turbine", "cashapp/turbine", ["{v}"]),
    ("truth", "google/truth", ["v{v}"]),
    ("hiltAndroid", "google/dagger", ["dagger-{v}"]),
    ("kotlinxCoroutines", "Kotlin/kotlinx.coroutines", ["{v}"]),
    ("kotlinxSerializationJson", "Kotlin/kotlinx.serialization", ["v{v}"]),
    ("media3", "androidx/media", ["{v}"]),
    ("leakcanary", "square/leakcanary", ["v{v}"]),
]
UNVERIFIABLE = ["agp", "composeBom", "coreKtx", "activityCompose", "lifecycle", "splashscreen", "navigationCompose",
                "room", "paging", "datastore", "securityCrypto", "workManager",
                "androidxTestExtJunit", "espresso", "hiltAndroidxExt"]


def http_status(repo, tag):
    """HTTP status of the tag page, or None if GitHub could not be reached at all (no network, DNS, timeout)."""
    req = urllib.request.Request(f"https://github.com/{repo}/releases/tag/{tag}", method="HEAD", headers={"User-Agent": "flowreel-verify"})
    try:
        with urllib.request.urlopen(req, timeout=20) as r:
            return r.status
    except urllib.error.HTTPError as e:
        return e.code                      # 404 = there is no such tag
    except (urllib.error.URLError, OSError):
        return None                        # could not ask: says nothing about the tag


def main():
    catalog = CATALOG.read_text()
    missing, unreachable, confirmed = [], [], []
    for key, repo, templates in CHECKS:
        m = re.search(rf'^{key}\s*=\s*"([^"]+)"', catalog, re.M)
        if not m:
            print(f"skip  {key}: not in catalog")
            continue
        version = m.group(1)
        statuses = [http_status(repo, t.format(v=version)) for t in templates]
        hit = next((t.format(v=version) for t, s in zip(templates, statuses) if s == 200), None)
        if hit:
            print(f"ok  {key} {version}  (tag {hit})")
            confirmed.append(key)
        elif all(s is None for s in statuses):
            print(f"UNREACHABLE  {key} {version}  - GitHub could not be contacted, so this was NOT checked")
            unreachable.append(key)
        else:
            print(f"MISSING  {key} {version}  - no such tag on {repo}")
            missing.append(key)
    present = [k for k in UNVERIFIABLE if re.search(rf'^{k}\s*=', catalog, re.M)]
    print(f"\nUNVERIFIED by design (published on Google Maven only): {', '.join(present)}")
    if missing:
        return tc.result(tc.FAIL, f"no such tag for: {', '.join(missing)}")
    if not confirmed:
        raise tc.Skipped("GitHub could not be reached, so no version was checked.")
    detail = f"{len(confirmed)} versions confirmed on GitHub; {len(unreachable)} not reachable; {len(present)} cannot be checked here at all"
    return tc.result(tc.PARTIAL, detail)   # the AndroidX/AGP entries can never be covered by this script


if __name__ == "__main__":
    sys.exit(tc.guarded(main))
