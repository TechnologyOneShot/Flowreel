#!/usr/bin/env python3
"""
A second line of defence for code that cannot be built here. The project does not compile without the Android/Compose/
Hilt/Room/... libraries, so a whole-project compile produces thousands of errors, almost all "unresolved reference" and
type-inference knock-on effects of them. Reading that output is hopeless; COMPARING it is not.

This compiles a baseline tree and a new tree with the real Kotlin compiler and reports the error messages that exist in
the new tree and not in the baseline, per file, leaving out "unresolved reference". What is left is either
  * ACTIONABLE - a kind of error that does not come from a missing library: calling a `suspend` function from ordinary
    code, a wrong or missing argument or parameter name of a PROJECT function, a redeclaration, an ambiguity; or
  * POSSIBLE CASCADE - everything else (type inference, annotation arguments, ... that follow from an unresolved library
    type). These must be read by a person; this script only shortlists them.

Verdict: FAIL if anything ACTIONABLE is new, PARTIAL if only possible cascades are new, PASS if nothing is new. A clean
result does not mean the code compiles - it means this class of mistake did not appear. The check is blind to anything
that involves a library type, because those are unresolved.

    python3 scripts/compile_diff_triage.py --base PATH_TO_OLD_TREE [--new PATH]     # new defaults to this repository
    python3 scripts/compile_diff_triage.py --self-test
Needs a Kotlin 2.x compiler (exit 2 without one).
"""
import collections
import os
import pathlib
import re
import shutil
import subprocess
import sys

import _toolchain as tc

ROOT = pathlib.Path(__file__).resolve().parent.parent
ACTIONABLE = re.compile(r"suspen\w+ function|can only be called|no parameter with name|cannot find a parameter|too many arguments|"
                        r"no value passed for parameter|conflicting overloads|redeclaration|overload resolution ambiguity|"
                        r"cannot access|is invisible|none of the following candidates", re.I)


def compile_errors(root, kotlinc, cp):
    files = sorted(p for p in root.rglob("*.kt") if "/build/" not in p.as_posix() and "/verification/" not in p.as_posix())
    out = tc.temp_dir("flowreel-triage-out")
    shutil.rmtree(out, ignore_errors=True)
    out.mkdir(parents=True)
    r = subprocess.run([str(kotlinc), "-nowarn", "-cp", cp, "-d", str(out), *map(str, files)], capture_output=True, text=True,
                       cwd=root, env={**os.environ, "JAVA_OPTS": "-Xmx2800m"}, timeout=1800)
    known = {f.relative_to(root).as_posix() for f in files}
    errs = collections.defaultdict(collections.Counter)
    for f, msg in re.findall(r"^(\S+\.kt):\d+:\d+: error: (.*)$", r.stdout + r.stderr, re.M):
        parts = pathlib.PurePosixPath(f.replace("\\", "/")).parts      # kotlinc may print the path without its first directories
        rel = next(("/".join(parts[i:]) for i in range(len(parts)) if "/".join(parts[i:]) in known), None)
        if rel:
            errs[rel][re.sub(r"\s+", " ", msg)[:200]] += 1
    return errs, len(files)


def delta(base, new, kotlinc, cp):
    b, bf = compile_errors(base, kotlinc, cp)
    n, nf = compile_errors(new, kotlinc, cp)
    rows = []
    for f in sorted(n):
        for msg, count in (n[f] - b.get(f, collections.Counter())).items():
            if not msg.startswith("unresolved reference"):
                rows.append((f, msg, count))
    return rows, (bf, sum(sum(c.values()) for c in b.values())), (nf, sum(sum(c.values()) for c in n.values()))


def verdict(rows):
    actionable = [r for r in rows if ACTIONABLE.search(r[1])]
    return (tc.FAIL if actionable else tc.PARTIAL if rows else tc.PASS), actionable


def main():
    base = tc.flag_value("--base")
    if not base:
        raise tc.Skipped("--base PATH is required: the tree to compare against (e.g. the previous release, unzipped).")
    kotlinc = tc.find_kotlinc()
    cp = tc.classpath(tc.kotlin_libs(kotlinc), tc.find_test_jars()[0])
    new = pathlib.Path(tc.flag_value("--new") or ROOT)
    rows, (bf, be), (nf, ne) = delta(pathlib.Path(base), new, kotlinc, cp)
    print(f"whole-project compile without Android jars: baseline {bf} files / {be} errors; new {nf} files / {ne} errors")
    code, actionable = verdict(rows)
    print(f"\nnew messages other than 'unresolved reference': {len(rows)} ({len(actionable)} actionable)")
    for f, msg, n in rows:
        print(f"  {'ACTIONABLE' if ACTIONABLE.search(msg) else 'cascade?   '} {f.split('/')[-1]:<34} x{n}  {msg[:110]}")
    detail = {tc.PASS: "no new error messages", tc.PARTIAL: f"{len(rows)} new message(s), all of kinds that follow from unresolved library types - read them",
              tc.FAIL: f"{len(actionable)} new error(s) that do not come from a missing library"}[code]
    return tc.result(code, detail)


def self_test():
    kotlinc = tc.find_kotlinc()
    cp = tc.classpath(tc.kotlin_libs(kotlinc), [])
    work = tc.temp_dir("flowreel-triage-selftest")
    shutil.rmtree(work, ignore_errors=True)
    for name, body in {
        "base": "package d\nsuspend fun work() {}\nfun ok() {}\n",
        "same": "package d\nsuspend fun work() {}\nfun ok() {}\n",
        "lib": "package d\nsuspend fun work() {}\nfun ok() {}\nfun usesLibrary(): Int = android.os.Process.myPid()\n",
        "bad": "package d\nsuspend fun work() {}\nfun ok() {}\nfun bad() { work() }\n",
    }.items():
        (work / name / "mod/src/main/java/d").mkdir(parents=True)
        (work / name / "mod/src/main/java/d/A.kt").write_text(body)
    r_same, r_lib, r_bad = (delta(work / "base", work / n, kotlinc, cp)[0] for n in ("same", "lib", "bad"))
    checks = [("an identical tree has no new errors -> PASS", verdict(r_same)[0] == tc.PASS),
              ("a new use of an unresolved library name is NOT reported (it is expected)", not r_lib),
              ("a suspend function called from ordinary code IS reported as actionable -> FAIL", verdict(r_bad)[0] == tc.FAIL and len(verdict(r_bad)[1]) == 1)]
    ok = True
    for label, good in checks:
        print(f"{'ok  ' if good else 'FAIL'}  self-test: {label}")
        ok &= good
    shutil.rmtree(work, ignore_errors=True)
    return tc.result(tc.PASS if ok else tc.FAIL, "the script's own self-test")


if __name__ == "__main__":
    sys.exit(tc.guarded(self_test if "--self-test" in sys.argv else main))
