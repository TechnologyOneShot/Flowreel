#!/usr/bin/env python3
"""
Fast, dependency-free structural checks for the Flowreel Kotlin sources.

These exist because the project was authored in an environment with no Android
SDK, so for a long time nothing could be compiled. They catch the mistakes that
repeated patching actually produced (an import that was never added, a module
that uses another without declaring it, an unbalanced brace) in about a second.

THIS IS NOT A COMPILER. Passing means "no structural fault of these four kinds",
never "it builds". CI runs it first as a cheap gate, then runs the real build.

    python3 scripts/static_checks.py              # run all checks, exit 1 on findings
    python3 scripts/static_checks.py --self-test  # prove each check can fail
"""
import _toolchain as _tc
import pathlib
import re
import sys


def load(root):
    files = {}
    for p in root.rglob("*"):
        posix = p.as_posix()
        if not p.is_file() or "/build/" in posix or "/." in posix:
            continue
        if p.suffix == ".kt" or p.name in ("build.gradle.kts", "settings.gradle.kts"):
            files[p.relative_to(root).as_posix()] = p.read_text()
        elif "/src/main/assets/" in posix:
            files[p.relative_to(root).as_posix()] = ""  # existence is all the asset check needs
    return files


def _skip_string(txt, i):
    """txt[i] is the opening quote of a (non-raw) string; returns the index just past it.
    Understands escapes and `${ ... }` templates, which may themselves contain strings."""
    n, j = len(txt), i + 1
    while j < n:
        c = txt[j]
        if c == "\\":
            j += 2
        elif c == '"':
            return j + 1
        elif c == "\n":
            return j  # unterminated; give up on this line rather than eat the file
        elif txt.startswith("${", j):
            depth, j = 1, j + 2
            while j < n and depth:
                if txt[j] == '"':
                    j = _skip_string(txt, j)
                    continue
                depth += (txt[j] == "{") - (txt[j] == "}")
                j += 1
        else:
            j += 1
    return n


def strip(txt):
    """Replace comments, strings, and char literals with placeholders so that
    braces and identifiers inside them don't count. A scanner, not a regex:
    a `//` inside "https://..." is not a comment (the first version got this wrong)."""
    out, i, n = [], 0, len(txt)
    while i < n:
        if txt.startswith('"""', i):
            j = txt.find('"""', i + 3)
            i = n if j == -1 else j + 3
            out.append('""')
        elif txt[i] == '"':
            i = _skip_string(txt, i)
            out.append('""')
        elif txt.startswith("//", i):
            j = txt.find("\n", i)
            i = n if j == -1 else j
        elif txt.startswith("/*", i):
            depth, i = 1, i + 2  # Kotlin block comments nest
            while i < n and depth:
                if txt.startswith("/*", i):
                    depth, i = depth + 1, i + 2
                elif txt.startswith("*/", i):
                    depth, i = depth - 1, i + 2
                else:
                    i += 1
            out.append(" ")
        elif txt[i] == "'":
            m = re.match(r"'(?:\\u[0-9a-fA-F]{4}|\\.|[^'\\])'", txt[i:])
            if m:
                i += m.end()
                out.append("''")
            else:
                out.append(txt[i])
                i += 1
        else:
            out.append(txt[i])
            i += 1
    return "".join(out)


PKG = re.compile(r"^package\s+([\w.]+)", re.M)
IMPORT = re.compile(r"^import\s+([\w.]+)(?:\s+as\s+\w+)?$", re.M)
DECL = re.compile(
    r"\b(?:fun\s+interface|class|interface|object|typealias|fun|val|var)\s+(?:<[^>]*>\s*)?(?:[\w.<>?, *]+\.)?([A-Za-z_]\w*)"
)
TOP = re.compile(
    r"^(?!\s*private\b)(?:public\s+|internal\s+)?(?:data\s+|sealed\s+|enum\s+|abstract\s+|open\s+|annotation\s+|value\s+|inline\s+|const\s+)*"
    r"(?:fun\s+interface|class|interface|object|typealias|fun|val|var)\s+(?:<[^>]*>\s*)?(?:[\w.<>?, *]+\.)?([A-Za-z_]\w*)",
    re.M,
)
GENERIC = {"map", "first", "launch", "let", "also", "apply", "run", "to", "use", "get", "set", "copy",
           "of", "invoke", "value", "name", "id", "size", "list", "error", "show", "items", "item"}


def kotlin(files):
    return {k: v for k, v in files.items() if k.endswith(".kt")}


def declared_symbols(files):
    """fully-qualified name set, and name -> {packages} for top-level declarations."""
    fq, top = set(), {}
    for txt in kotlin(files).values():
        m = PKG.search(txt)
        if not m:
            continue
        for d in DECL.findall(txt):
            fq.add(f"{m.group(1)}.{d}")
        for mm in TOP.finditer(txt):
            top.setdefault(mm.group(1), set()).add(m.group(1))
    return fq, top


def check_braces(files):
    out = []
    for path, txt in kotlin(files).items():
        s = strip(txt)
        if s.count("{") != s.count("}"):
            out.append(f"{path}: unbalanced braces ({s.count('{')} open, {s.count('}')} close)")
    return out


def check_unresolved_imports(files):
    fq, _ = declared_symbols(files)
    out = []
    for path, txt in kotlin(files).items():
        for imp in IMPORT.findall(txt):
            if imp.startswith("com.flowreel.") and imp not in fq and not imp.endswith((".BuildConfig", ".R")):
                out.append(f"{path}: import {imp} does not resolve to any declaration")
    return out


def check_missing_imports(files):
    _, top = declared_symbols(files)
    out = []
    for path, txt in kotlin(files).items():
        m = PKG.search(txt)
        if not m:
            continue
        mypkg = m.group(1)
        imported = {i.rsplit(".", 1)[-1] for i in IMPORT.findall(txt)}
        stars = {i[:-2] for i in re.findall(r"^import\s+([\w.]+\.\*)$", txt, re.M)}
        body = re.sub(r"^(package|import)[^\n]*", " ", strip(txt), flags=re.M)
        used = set(re.findall(r"(?<![\w.])([A-Z]\w*)\b", body))
        used |= set(re.findall(r"(?<![\w.])([a-z]\w*)\s*\(", body)) - GENERIC
        local = set(DECL.findall(body))
        for name in sorted(used):
            pk = top.get(name)
            if not pk or name in local or name in imported or mypkg in pk or any(s in pk for s in stars):
                continue
            out.append(f"{path}: uses {name} (declared in {sorted(pk)}) without importing it")
    return out


def check_module_dependencies(files):
    """Every module that imports another module's package must declare project(...) on it."""
    incs = re.findall(r'include\("([^"]+)"\)', files.get("settings.gradle.kts", ""))
    mods = {}
    for name in incs:
        gradle = files.get(name.strip(":").replace(":", "/") + "/build.gradle.kts")
        if gradle is None:
            continue
        ns = re.search(r'namespace\s*=\s*"([^"]+)"', gradle)
        # pure-JVM modules (e.g. :core:model) have no Android namespace; their package follows the path.
        mods[name] = (name.strip(":").replace(":", "/"), ns.group(1) if ns else "com.flowreel." + name.strip(":").replace(":", "."), gradle)
    out = []
    for name, (d, _, gradle) in mods.items():
        declared = set(re.findall(r'project\("(:[^"]+)"\)', gradle))
        used = set()
        for path, txt in kotlin(files).items():
            if not path.startswith(d + "/"):
                continue
            for imp in IMPORT.findall(txt):
                best = None
                for other, (_, ons, _) in mods.items():
                    if imp.startswith(ons + ".") and (best is None or len(ons) > len(mods[best][1])):
                        best = other
                if best and best != name:
                    used.add(best)
        for u in sorted(used - declared):
            out.append(f"{name}: imports from {u} but declares no project(\"{u}\") dependency")
    return out


def check_demo_assets(files):
    """Demo mode promises bundled clips and thumbnails; a missing file is a video that can't play."""
    catalog = next((txt for path, txt in files.items() if path.endswith("network/demo/DemoCatalog.kt")), None)
    if catalog is None:
        return []
    out = []
    for n in re.findall(r"\blocal\((\d+),", catalog):
        for asset in (f"app/src/main/assets/demo/clip_{n}.mp4", f"app/src/main/assets/demo/thumb_{n}.jpg"):
            if asset not in files:
                out.append(f"DemoCatalog.kt: local({n}, ...) needs {asset}, which does not exist")
    return out


_DELEGATE = re.compile(r"^[ \t]*(?:(?:private|internal|public|protected)[ \t]+)?(val|var)[ \t]+\w+(?:[ \t]*:[ \t]*[^=\n]+?)?[ \t]+by[ \t]+([^\n]*(?:\n[ \t]+[^\n]*){0,2})", re.M)
_COMPOSE_STATE = re.compile(r"\b(mutableStateOf|mutableIntStateOf|mutableFloatStateOf|mutableLongStateOf|\w+AsState|collectAsStateWithLifecycle|animateFloat|animateColor|animateValue|derivedStateOf|produceState|rememberSaveable|rememberUpdatedState)\b")   # \w+AsState: collectAsState, animate*AsState, currentBackStackEntryAsState, ...


def check_compose_state_delegates(files):
    """`val x by <a Compose State>` needs `import androidx.compose.runtime.getValue` (and `setValue` for a `var`); without it kotlinc says
    "Type 'State<…>' has no method 'getValue(…)', so it cannot serve as a delegate". The fourth real build failed on exactly this."""
    out = []
    for path, text in files.items():
        if not path.endswith(".kt") or "/src/test/" in path:
            continue
        need_set = False
        uses = [m for m in _DELEGATE.finditer(text) if _COMPOSE_STATE.search(m.group(2))]
        if not uses:
            continue
        need_set = any(m.group(1) == "var" for m in uses)
        star = "import androidx.compose.runtime.*" in text
        missing = [n for n, need in (("getValue", True), ("setValue", need_set)) if need and not star and f"import androidx.compose.runtime.{n}" not in text]
        if missing:
            line = text[:uses[0].start()].count("\n") + 1
            out.append(f"{path}:{line}: a Compose State delegate but no `import androidx.compose.runtime.{'` / `'.join(missing)}`")
    return out


def check_coil_crossfade_import(files):
    """In Coil 3, `.crossfade(...)` on ImageLoader.Builder / ImageRequest.Builder is an EXTENSION in `coil3.request` (verified in Coil's source),
    so it needs `import coil3.request.crossfade`; without it kotlinc says "Unresolved reference 'crossfade'" (the sixth real build)."""
    out = []
    for path, text in files.items():
        if path.endswith(".kt") and "/src/test/" not in path and re.search(r"\.crossfade\(", text) and "import coil3.request.crossfade" not in text and "import coil3.request.*" not in text:
            out.append(f"{path}: calls `.crossfade(...)` but does not `import coil3.request.crossfade`")
    return out


CHECKS = [
    ("balanced braces", check_braces),
    ("imports resolve", check_unresolved_imports),
    ("no missing imports", check_missing_imports),
    ("module dependencies declared", check_module_dependencies),
    ("demo assets exist", check_demo_assets),
    ("Compose State delegates have their getValue/setValue import", check_compose_state_delegates),
    ("Coil crossfade has its extension import", check_coil_crossfade_import),
]


def run(files):
    failed = False
    for label, fn in CHECKS:
        found = fn(files)
        print(f"{'FAIL' if found else 'ok  '}  {label}")
        for line in found[:25]:
            print(f"        {line}")
        failed |= bool(found)
    return not failed


def self_test(files):
    """Plant one fault per check, in memory, and require that exactly that check notices."""
    def mutate(path, old, new):
        assert old in files[path], f"self-test fixture drifted: {old!r} not in {path}"
        mutated = dict(files)
        mutated[path] = files[path].replace(old, new, 1)
        return mutated

    s = "feature/settings/src/main/java/com/flowreel/feature/settings/SettingsScreen.kt"
    cases = [
        ("balanced braces", check_braces, mutate(s, "@Composable\nprivate fun SectionHeader", "{\n@Composable\nprivate fun SectionHeader")),
        ("imports resolve", check_unresolved_imports, mutate(s, "import com.flowreel.core.designsystem.theme.Spacing", "import com.flowreel.core.designsystem.theme.SpacingTypo")),
        ("no missing imports", check_missing_imports, mutate(s, "import com.flowreel.core.designsystem.theme.Spacing\n", "")),
        ("module dependencies declared", check_module_dependencies,
         mutate("feature/settings/build.gradle.kts", 'implementation(project(":core:designsystem"))', "")),
        ("demo assets exist", check_demo_assets,
         mutate("core/network/src/main/java/com/flowreel/core/network/demo/DemoCatalog.kt", "local(3, ", "local(9, ")),
        ("Compose State delegates have their getValue/setValue import", check_compose_state_delegates,
         mutate("core/ui/src/main/java/com/flowreel/core/ui/component/LoadingSkeleton.kt", "import androidx.compose.runtime.getValue\n", "")),
        ("Coil crossfade has its extension import", check_coil_crossfade_import,
         mutate("app/src/main/java/com/flowreel/app/FlowreelApplication.kt", "import coil3.request.crossfade\n", "")),
    ]
    ok = True
    for label, fn, mutated in cases:
        caught = bool(fn(mutated))
        clean_before = not fn(files)
        print(f"{'ok  ' if caught and clean_before else 'FAIL'}  self-test: '{label}' "
              f"{'detects its planted fault' if caught else 'MISSED its planted fault'}"
              f"{'' if clean_before else ' (and the real tree was not clean)'}")
        ok &= caught and clean_before
    return ok


if __name__ == "__main__":
    tree = load(pathlib.Path(__file__).resolve().parent.parent)
    good = self_test(tree) if "--self-test" in sys.argv else run(tree)
    sys.exit(_tc.result(_tc.PASS if good else _tc.FAIL, ("the script's own self-test" if "--self-test" in sys.argv else "structural checks") if good else "see the FAIL lines above"))
