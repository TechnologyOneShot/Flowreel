#!/usr/bin/env python3
"""
Finds names the project USES but never DEFINES, using the real Kotlin compiler.

Why it exists: `DownloadsUiState.kt` lost half its contents (including its `package` line) in a sandbox
recovery, and nothing noticed for three phases: no grep- or regex-based check can tell that a function
is called but defined nowhere. A compiler can. Without the Android/Compose/Hilt/Room/Retrofit/Media3
jars it reports thousands of errors, almost all of which are members of those libraries; this script
compiles everything anyway and keeps only the unresolved names that

  1. are not declared anywhere in the project's own sources, and
  2. are not imported by the file that uses them,

then compares them to `verification/undefined_symbols_baseline.txt` — the list of names that were
reviewed by hand and each found to be a member or type of an external library. A NEW name that is not
on that list is a candidate missing definition.

LIMITS: it only sees names declared NOWHERE. A call to a real-but-wrong-signature function, a name
shadowed by a different declaration, or anything involving external types is invisible to it. It is a
net with big holes; the real build is the real check.

    python3 scripts/undefined_symbols.py                  # check against the baseline (exit 1 on new names)
    python3 scripts/undefined_symbols.py --write-baseline # accept the current residual list
    python3 scripts/undefined_symbols.py --self-test      # prove it notices a deleted definition

Needs a Kotlin 2.x compiler (found via --kotlinc, $KOTLINC, $KOTLIN_HOME or PATH - see scripts/_toolchain.py) and a JDK.
A missing compiler gives exit 2 (SKIPPED / NOT VERIFIED), never a pass.
"""
import collections, os, pathlib, re, shutil, subprocess, sys, tempfile

import _toolchain as tc

ROOT = pathlib.Path(__file__).resolve().parent.parent
BASELINE = ROOT / "verification" / "undefined_symbols_baseline.txt"


def residual_names(root):
    kotlinc = tc.find_kotlinc()
    jars = tc.kotlin_libs(kotlinc) + [j for j in tc.find_test_jars()[0] if re.match(r"^(junit|truth|guava)", j.name)]
    files = [str(p) for p in root.rglob("*.kt") if "/build/" not in p.as_posix() and "androidTest" not in p.as_posix()]
    out = pathlib.Path(tempfile.mkdtemp())
    tc.find_java()
    proc = subprocess.run([str(kotlinc), "-nowarn", "-cp", tc.classpath(jars), "-d", str(out), *files],
                          capture_output=True, text=True, timeout=900, cwd=root, env={**os.environ, "JAVA_OPTS": "-Xmx2500m"})
    shutil.rmtree(out, ignore_errors=True)
    errs = re.findall(r"^(\S+\.kt):(\d+):(\d+): error: unresolved reference '([^']+)'", proc.stdout + proc.stderr, re.M)
    declared = set()
    declared_callable = set()   # names a CALL `name(...)` can legitimately resolve to
    for p in root.rglob("*.kt"):
        t = p.read_text()
        declared |= set(re.findall(r"\b(?:class|interface|object|typealias|fun|val|var)\s+(?:<[^>]*>\s*)?(?:[\w.<>?, *]+\.)?([A-Za-z_]\w*)", t))
        declared |= set(re.findall(r"\bfun\s+interface\s+(\w+)", t))
        declared_callable |= set(re.findall(r"\bfun\s+(?:<[^>]*>\s*)?(?:[\w.<>?, *]+\.)?(\w+)\s*\(", t))
        declared_callable |= set(re.findall(r"\b(?:class|object|interface|typealias)\s+(\w+)", t))
        declared_callable |= set(re.findall(r"\bfun\s+interface\s+(\w+)", t))
        # a val / parameter whose TYPE is a function type can be invoked: `onClick()`
        declared_callable |= set(re.findall(r"\b(\w+)\s*:\s*(?:suspend\s+)?(?:@\w+\s+)?\(", t))
        declared_callable |= set(re.findall(r"\b(\w+)\s*:\s*[\w.<>?]+\s*->", t))
        for body in re.findall(r"enum class \w+[^{]*\{(.*?)\n\}", t, re.S):
            declared |= set(re.findall(r"^\s*([A-Z][A-Z0-9_]*)\s*[,;(]?", body, re.M))
        declared |= set(re.findall(r"^\s*(?:private\s+|internal\s+)?(?:val|var)\s+(\w+)", t, re.M))
        declared |= set(re.findall(r"\b(\w+)\s*:\s*[A-Z@(]", t))
    cache, found = {}, collections.defaultdict(list)
    for f, line, col, name in errs:
        fp = (root / f)
        if fp not in cache:
            txt = fp.read_text()
            cache[fp] = (set(re.findall(r"^import\s+[\w.]*\.(\w+)", txt, re.M)) | set(re.findall(r"^import\s+.*\bas\s+(\w+)", txt, re.M)),
                         txt.splitlines())
        imported, lines = cache[fp]
        if name in imported:
            continue
        src = lines[int(line) - 1] if int(line) <= len(lines) else ""
        at = src.find(name, max(int(col) - 1, 0))
        is_call = at >= 0 and src[at + len(name):].lstrip().startswith("(")
        # `x.progressFraction()` is only satisfied by a FUNCTION of that name. A property of the same name
        # declared somewhere else (MiniPlayerUiState.progressFraction) must not hide a missing function.
        if name in (declared_callable if is_call else declared):
            continue
        found[name].append(f"{f}:{line}" + ("  [a call]" if is_call else ""))
    return found, len(errs)


def read_baseline():
    if not BASELINE.exists():
        return set()
    return {l.strip() for l in BASELINE.read_text().splitlines() if l.strip() and not l.startswith("#")}


def main():
    found, total = residual_names(ROOT)
    if "--write-baseline" in sys.argv:
        BASELINE.parent.mkdir(exist_ok=True)
        BASELINE.write_text(
            "# Names the compiler could not resolve, that the project does not declare and the file does not import,\n"
            "# each reviewed by hand in Phase 7C and found to be a member or type of an external library\n"
            "# (Android, Compose, Navigation, Paging, WorkManager, Media3, Room, OkHttp, serialization, Truth).\n"
            "# A name NOT on this list is a candidate missing definition. Regenerate only after reviewing the diff.\n"
            + "\n".join(sorted(found)) + "\n")
        print(f"baseline written: {len(found)} names (from {total} unresolved-reference errors)")
        return tc.result(tc.PASS, "baseline written - review its diff before committing")
    new = {n: locs for n, locs in found.items() if n not in read_baseline()}
    print(f"{total} unresolved-reference errors; {len(found)} distinct names not declared or imported; {len(new)} not on the reviewed baseline")
    for name, locs in sorted(new.items()):
        print(f"  NEW  {name}   e.g. {locs[0]}  (+{len(locs) - 1} more)")
    if new:
        return tc.result(tc.FAIL, f"{len(new)} unresolved name(s) are declared nowhere and are not on the reviewed baseline")
    return tc.result(tc.PASS, "every unresolved name is on the reviewed baseline of external-library members (this check cannot see wrong signatures or external types)")


def self_test():
    """Delete a real definition from a COPY of the tree; the script must notice."""
    tmp = pathlib.Path(tempfile.mkdtemp()) / "copy"
    shutil.copytree(ROOT, tmp, ignore=shutil.ignore_patterns(".git", "build", ".gradle"))
    target = tmp / "feature/downloads/src/main/java/com/flowreel/feature/downloads/DownloadsUiState.kt"
    text = target.read_text()
    assert "internal fun DownloadItem.progressFraction()" in text, "self-test fixture drifted"
    target.write_text(re.sub(r"internal fun DownloadItem\.progressFraction\(\)[^\n]*\n[^\n]*\n", "", text, count=1))
    found, _ = residual_names(tmp)
    ok = "progressFraction" in found and "progressFraction" not in read_baseline()
    print(f"{'ok  ' if ok else 'FAIL'}  self-test: deleting DownloadItem.progressFraction() "
          f"{'is reported as a new undefined name' if ok else 'WAS NOT DETECTED'}")
    shutil.rmtree(tmp.parent, ignore_errors=True)
    return tc.result(tc.PASS if ok else tc.FAIL, "the script's own self-test")


if __name__ == "__main__":
    sys.exit(tc.guarded(self_test if "--self-test" in sys.argv else main))
