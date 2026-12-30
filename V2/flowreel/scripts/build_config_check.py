#!/usr/bin/env python3
"""
Four mistakes that stop a Gradle build, a migration test or an install before a single line of app code matters, none of which
needs the Android toolchain to find:

  1. VERSION-CATALOG ACCESSORS — every `libs.x.y` / `libs.plugins.x` / `libs.versions.x` used in a *.kts file must
     exist in gradle/libs.versions.toml (a misspelt alias is a Gradle script-compilation error).
  2. MANIFEST `android:exported` — every <activity>/<service>/<receiver>/<provider> that has an <intent-filter>
     must say whether it is exported (required since Android 12; otherwise the app cannot be installed).
  3. RESOURCE REFERENCES — every `@drawable/foo`, `@string/foo`, `@color/foo`, `@mipmap/foo`, `@xml/foo` ... in a
     resource or manifest file, and every `R.drawable.foo` in Kotlin, must be defined by some module's res/.

LIMITS: text-based. It does not resolve resource *qualifiers* (a resource defined only for night/v26 counts as
defined), library-provided resources (e.g. `@string/...` from an AAR) or style parents. A clean run means "none of
those three mistakes was found", not "AAPT2 will link".

    python3 scripts/build_config_check.py [--self-test]
"""
import pathlib, re, sys, tomllib

import _toolchain as tc
import xml.etree.ElementTree as ET

ROOT = pathlib.Path(__file__).resolve().parent.parent
ANDROID = "{http://schemas.android.com/apk/res/android}"
SUFFIX = {"get", "asProvider", "asString", "orNull", "map"}
TYPES = {"drawable", "mipmap", "string", "color", "xml", "raw", "layout", "style", "dimen", "bool", "integer", "array", "plurals", "menu", "anim", "font"}

def load(root):
    d = {"toml": "", "kts": {}, "xml": {}, "kt": {}, "resfiles": set()}
    for p in root.rglob("*"):
        s = p.as_posix()
        if not p.is_file() or "/build/" in s or "/." in s or "/.git/" in s: continue
        rel = p.relative_to(root).as_posix()
        if rel == "gradle/libs.versions.toml": d["toml"] = p.read_text()
        elif p.suffix == ".kts": d["kts"][rel] = p.read_text()
        elif p.suffix == ".kt" and "/src/test/" not in s and "androidTest" not in s: d["kt"][rel] = p.read_text()
        elif p.suffix == ".xml": d["xml"][rel] = p.read_text()
        m = re.search(r"/res/([a-z]+)(?:-[\w-]+)?/([^/]+)\.[\w.]+$", s)
        if m: d["resfiles"].add((m.group(1), m.group(2).replace(".", "_")))
    return d

def check_catalog(d):
    cat = tomllib.loads(d["toml"])
    acc = {"libs": set(), "plugins": set(), "versions": set(), "bundles": set()}
    for kind, key in (("libs", "libraries"), ("plugins", "plugins"), ("versions", "versions"), ("bundles", "bundles")):
        acc[kind] = {tuple(re.split(r"[-_.]", k)) for k in cat.get(key, {})}
    # a group accessor (libs.compose) is valid whenever any entry starts with it
    prefixes = {k: {t[:i] for t in v for i in range(1, len(t) + 1)} for k, v in acc.items()}
    out = []
    for path, text in d["kts"].items():
        for m in re.finditer(r"\blibs\.([A-Za-z][\w.]*)", text):
            toks = m.group(1).split(".")
            kind = "libs"
            if toks[0] in ("plugins", "versions", "bundles") and len(toks) > 1: kind, toks = toks[0], toks[1:]
            ok = any(tuple(toks[:k]) in acc[kind] and all(t in SUFFIX for t in toks[k:]) for k in range(len(toks), 0, -1))
            if not ok:
                line = text[:m.start()].count("\n") + 1
                out.append(f"{path}:{line}: `libs.{m.group(1)}` is not in gradle/libs.versions.toml")
    return out

def check_exported(d):
    out = []
    for path, text in d["xml"].items():
        if not path.endswith("AndroidManifest.xml"): continue
        for el in ET.fromstring(text).iter():
            if el.tag in ("activity", "service", "receiver", "provider", "activity-alias") and el.find("intent-filter") is not None \
                    and el.get(ANDROID + "exported") is None:
                out.append(f"{path}: <{el.tag} {el.get(ANDROID + 'name')}> has an intent-filter but no android:exported")
    return out

def check_resources(d):
    defined = set(d["resfiles"])
    for path, text in d["xml"].items():
        if "/res/values" in path:
            for el in ET.fromstring(text).iter():
                nm = el.get("name")
                if nm and el.tag in ("string", "color", "style", "dimen", "bool", "integer", "string-array", "integer-array", "array", "plurals"):
                    defined.add(("array" if el.tag.endswith("array") else el.tag, nm.replace(".", "_")))
    out = []
    for path, text in d["xml"].items():
        for m in re.finditer(r"@(\w+)/([\w.]+)", text):
            typ, name = m.group(1), m.group(2).replace(".", "_")
            if typ in TYPES and (typ, name) not in defined:
                out.append(f"{path}: @{typ}/{m.group(2)} is not defined by any res/ directory")
    for path, text in d["kt"].items():
        for m in re.finditer(r"\bR\.(drawable|string|color|raw|mipmap|xml|dimen|layout)\.(\w+)", text):
            if (m.group(1), m.group(2)) not in defined:
                out.append(f"{path}: R.{m.group(1)}.{m.group(2)} is not defined by any res/ directory")
    return out

def check_room_schema_export(d):
    """A module that says exportSchema = true must also tell KSP where to write it and let the test APK read it."""
    out = []
    for path, text in d["kt"].items():
        if "@Database" not in text or "exportSchema = true" not in text: continue
        module = path.split("/src/")[0]
        gradle = d["kts"].get(f"{module}/build.gradle.kts", "")
        if "room.schemaLocation" not in gradle:
            out.append(f"{module}: exportSchema = true but its build.gradle.kts sets no room.schemaLocation (nothing would be exported)")
        if not re.search(r'getByName\("androidTest"\)\.assets\.srcDir\([^)]*schemas', gradle):
            out.append(f"{module}: the schemas directory is not an androidTest asset root, so MigrationTestHelper cannot read the JSON")
    return out

def check_placeholder_rules_agree(d):
    """The placeholder/local-host lists exist twice (BackendConfig.kt at runtime, app/build.gradle.kts at build time)."""
    kt = d["kt"].get("core/common/src/main/java/com/flowreel/core/common/config/BackendConfig.kt", "")
    gr = d["kts"].get("app/build.gradle.kts", "")
    def lst(text, name):
        m = re.search(name + r"\s*=\s*listOf\(([^)]*)\)", text)
        return sorted(re.findall(r'"([^"]+)"', m.group(1))) if m else None
    out = []
    for kt_name, gradle_name in (("reservedDomains", "reservedPlaceholderDomains"), ("reservedSuffixes", "reservedPlaceholderSuffixes"), ("localHosts", "localDevelopmentHosts")):
        a, b = lst(kt, kt_name), lst(gr, gradle_name)
        if a is None or b is None:
            out.append(f"cannot find {kt_name} in BackendConfig.kt and/or {gradle_name} in app/build.gradle.kts")
        elif a != b:
            out.append(f"{kt_name} in BackendConfig.kt {a} differs from {gradle_name} in app/build.gradle.kts {b}")
    return out

def _ver(s):
    m = re.match(r"(\d+)\.(\d+)(?:\.(\d+))?", s or "")
    return tuple(int(x or 0) for x in m.groups()) if m else None


def check_hilt_needs_agp(d):
    """The Hilt Gradle plugin of Dagger/Hilt 2.59 and later refuses to run with AGP below 9.0.0 (Dagger release notes for 2.59 and
    2.59.1); 2.58 and earlier work with AGP 8. A version-existence check cannot see this: the first real build failed on it."""
    v = tomllib.loads(d["toml"]).get("versions", {})
    hilt, agp = _ver(v.get("hiltAndroid")), _ver(v.get("agp"))
    if hilt is None or agp is None:
        return ["cannot read `hiltAndroid` and `agp` from gradle/libs.versions.toml"]
    if hilt >= (2, 59, 0) and agp < (9, 0, 0):
        return [f"hiltAndroid {v['hiltAndroid']} needs AGP 9.0.0 or newer, but agp is {v['agp']}: use Hilt 2.58 or move to AGP 9"]
    return []

def check_no_qualified_java_in_kts(d):
    """In a Gradle Kotlin-DSL script `java` is the Gradle `java` EXTENSION, so `java.net.URI(...)` / `java.util.Properties()` fail with
    "Unresolved reference: net". Import the class and use its simple name. (The second real build failed on exactly this.)"""
    rx = re.compile(r"(?<![\w.])java\.(util|net|io|nio|time|math|text|security|lang)\.")
    out = []
    for path, text in d["kts"].items():
        for n, line in enumerate(text.splitlines(), 1):
            if not line.lstrip().startswith(("import ", "//")) and rx.search(line):
                out.append(f"{path}:{n}: fully-qualified `java.{rx.search(line).group(1)}.…` in a Gradle script; add an import and use the simple name")
    return out

CHECKS = [("catalog accessors exist", check_catalog), ("no fully-qualified java.* in Gradle scripts (the `java` extension shadows the package)", check_no_qualified_java_in_kts), ("Hilt version is compatible with the AGP version", check_hilt_needs_agp), ("placeholder rules agree (BackendConfig.kt = app/build.gradle.kts)", check_placeholder_rules_agree), ("Room schema export is wired (location + androidTest assets)", check_room_schema_export), ("manifest components declare android:exported", check_exported), ("resource references resolve", check_resources)]

def run(d):
    bad = False
    for label, fn in CHECKS:
        res = fn(d); print(f"{'FAIL' if res else 'ok  '}  {label}" + (f"  ({len(res)})" if res else ""))
        for r in res[:20]: print("        " + r)
        bad |= bool(res)
    return 0 if not bad else 1

def self_test(d):
    import copy
    def mut(path_key, sub_key, old, new):
        e = copy.deepcopy(d); assert old in e[path_key][sub_key], f"fixture drifted: {old!r}"
        e[path_key][sub_key] = e[path_key][sub_key].replace(old, new, 1); return e
    kts = next(k for k, v in d["kts"].items() if "libs.hilt.android" in v)
    man = "app/src/main/AndroidManifest.xml"
    ico = next(k for k, v in d["xml"].items() if "@drawable/ic_launcher_foreground" in v)
    cases = [("catalog accessors exist", check_catalog, mut("kts", kts, "libs.hilt.android", "libs.hilt.androidd")),
             ("Room schema export is wired (location + androidTest assets)", check_room_schema_export, mut("kts", "core/database/build.gradle.kts", 'getByName("androidTest").assets.srcDir', 'getByName("androidTestX").assets.srcDir')),
             ("placeholder rules agree (BackendConfig.kt = app/build.gradle.kts)", check_placeholder_rules_agree, mut("kts", "app/build.gradle.kts", '"example.com", "example.org", "example.net")', '"example.com", "example.org")')),
             ("Hilt version is compatible with the AGP version", check_hilt_needs_agp, (lambda e: (e.__setitem__("toml", e["toml"].replace('hiltAndroid = "2.58"', 'hiltAndroid = "2.60"', 1)), e)[1])(copy.deepcopy(d))),
             ("no fully-qualified java.* in Gradle scripts (the `java` extension shadows the package)", check_no_qualified_java_in_kts, mut("kts", "app/build.gradle.kts", "Properties()", "java.util.Properties()")),
             ("manifest components declare android:exported", check_exported, mut("xml", man, 'android:exported="true"', "")),
             ("resource references resolve", check_resources, mut("xml", ico, "@drawable/ic_launcher_foreground", "@drawable/ic_launcher_foregroundd"))]
    ok = True
    for label, fn, mutated in cases:
        caught, clean = bool(fn(mutated)), not fn(d)
        print(f"{'ok  ' if caught and clean else 'FAIL'}  self-test: '{label}' {'detects its planted fault' if caught else 'MISSED its planted fault'}{'' if clean else ' (real tree not clean)'}")
        ok &= caught and clean
    return 0 if ok else 1

if __name__ == "__main__":
    data = load(ROOT)
    if "--self-test" in sys.argv:
        sys.exit(tc.result(tc.PASS if self_test(data) == 0 else tc.FAIL, "the script's own self-test"))
    rc = run(data)
    sys.exit(tc.result(tc.PASS if rc == 0 else tc.FAIL, "none of the mistakes it looks for was found (text-based: ignores resource qualifiers)" if rc == 0 else "see the FAIL lines above"))
