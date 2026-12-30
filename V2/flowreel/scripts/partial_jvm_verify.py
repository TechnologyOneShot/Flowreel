#!/usr/bin/env python3
"""
Compile and run the part of the project that needs NOTHING but Kotlin's standard library, using the REAL Kotlin
compiler and the REAL JUnit - on a machine that has no Android SDK, no Maven access and no Gradle dependency resolution.

WHAT THIS IS: a partial check. It compiles every main source file whose imports are satisfied here and runs every test
whose code compiles. WHAT THIS IS NOT: the project's build. `./gradlew testDebugUnitTest` is the real thing.

Nothing is skipped silently. The report lists
  * source and test files NOT attempted because they import Android/Compose/Hilt/Room/Retrofit/OkHttp/Media3/... ,
  * files attempted but dropped because they did not compile (with the compiler's reason),
  * how many `@Test` methods the project declares versus how many actually ran.
So the exit code can say PARTIAL (3) instead of PASS (0) whenever anything was not run - which, for this project, is always.

Needs: a Kotlin 2.x compiler, a JDK, and the JUnit/Truth/Guava jars - see scripts/_toolchain.py for how they are found
(--kotlinc, $KOTLINC, $KOTLIN_HOME, $FLOWREEL_TEST_JARS ...). A missing prerequisite gives exit 2 (SKIPPED), never a pass.
Truth from a Linux package may be older than the 1.4.x the project uses; a test using a newer method then fails to
compile and is listed, not hidden.

    python3 scripts/partial_jvm_verify.py [--out DIR] [--kotlinc PATH]
    python3 scripts/partial_jvm_verify.py --write-status verification/TEST_STATUS.md   # also write the per-class status table
    python3 scripts/partial_jvm_verify.py --self-test      # prove it reports a failing test and lists what it skipped
"""
import pathlib
import re
import shutil
import subprocess
import sys
import textwrap

import _toolchain as tc

ROOT = pathlib.Path(__file__).resolve().parent.parent
# A test annotation at the start of a line OR right after `{` / `;` (so `class T { @Test fun x() {} }` is counted too).
TEST_ANNOTATION = re.compile(r"(?:^|[{;])\s*@Test\b", re.M)
ALLOWED = ("kotlin.", "java.", "javax.inject", "kotlinx.coroutines.", "com.flowreel.", "org.junit", "com.google.common.truth")

RUNNER = textwrap.dedent("""
    import org.junit.runner.JUnitCore
    import org.junit.runner.notification.Failure
    import org.junit.runner.notification.RunListener
    import org.junit.runner.Description
    object RunAll {
        @JvmStatic fun main(args: Array<String>) {
            val started = mutableListOf<String>(); val failed = mutableMapOf<String, String>()
            val core = JUnitCore()
            core.addListener(object : RunListener() {
                override fun testStarted(d: Description) { started += d.className + "#" + d.methodName }
                override fun testFailure(f: Failure) { failed[f.description.className + "#" + f.description.methodName] = (f.message ?: f.exception.toString()).replace("\\n", " | ") }
            })
            val result = core.run(*args.map { Class.forName(it) }.toTypedArray())
            started.forEach { println(if (it in failed) "FAIL  " + it + " :: " + failed[it] else "PASS  " + it) }
            println("SUMMARY run=" + result.runCount + " failed=" + result.failureCount + " ignored=" + result.ignoreCount)
            System.exit(if (result.wasSuccessful()) 0 else 1)
        }
    }
""")


def sh(cmd, timeout=600, cwd=None):
    r = subprocess.run([str(c) for c in cmd], capture_output=True, text=True, timeout=timeout, cwd=cwd)
    return r.returncode, r.stdout + r.stderr


def imports(p):
    return re.findall(r"^import\s+([\w.]+)", p.read_text(), re.M)


def survey(root):
    """(main, test, not_attempted): files whose imports are all satisfiable, and those that are not (with the import that rules them out)."""
    main, test, excluded = [], [], {}
    for p in sorted(root.rglob("*.kt")):
        s = p.as_posix()
        if "/build/" in s or "androidTest" in s:
            continue
        blocked = next((i for i in imports(p) if not i.startswith(ALLOWED)), None)
        if blocked:
            excluded[p] = blocked
            continue
        (test if "/src/test/" in s else main).append(p)
    return main, test, excluded


def extract(path, start_pat, end_pat=None):
    t = path.read_text()
    m = re.search(start_pat, t, re.M)
    assert m, (path, start_pat)
    return t[m.start():] if end_pat is None else t[m.start():t.index(end_pat, m.start())]


def generated(root, gen_dir):
    """Pieces of files that mix pure code with Android/Compose code, copied VERBATIM (no edits)."""
    gen_dir.mkdir(parents=True, exist_ok=True)
    made = []
    color = root / "core/designsystem/src/main/java/com/flowreel/core/designsystem/theme/Color.kt"
    body = extract(color, r"^internal data class ColorRoles", "internal fun ColorRoles.toLightScheme")
    (gen_dir / "ColorRolesAndPalette.kt").write_text("package com.flowreel.core.designsystem.theme\n\n" + body)
    made.append("Color.kt: ColorRoles + Palette (verbatim; the Compose converters are left out)")
    vm = root / "feature/watch/src/main/java/com/flowreel/feature/watch/WatchViewModel.kt"
    fns = extract(vm, r"^internal fun autoplayNextId\(").rstrip()
    (gen_dir / "WatchPureFunctions.kt").write_text(
        "package com.flowreel.feature.watch\n\nimport com.flowreel.core.model.Video\nimport com.flowreel.core.player.PlayerState\n\n" + fns + "\n")
    made.append("WatchViewModel.kt: autoplayNextId + needsPlaybackStart (verbatim)")
    return sorted(gen_dir.glob("*.kt")), made


def count_tests(root, marker):
    n = 0
    for p in root.rglob("*.kt"):
        if "/build/" not in p.as_posix() and marker in p.as_posix():
            n += len(TEST_ANNOTATION.findall(p.read_text()))
    return n


def run(root, out, kotlinc, with_generated=True, say=print):
    """Compile and run. Returns a dict describing exactly what was and was not done."""
    libs, (test_jars, _) = tc.kotlin_libs(kotlinc), tc.find_test_jars()
    java = tc.find_java()
    cp = tc.classpath(libs, test_jars)
    if out.exists():
        shutil.rmtree(out)
    classes = out / "classes"
    classes.mkdir(parents=True)
    main_files, test_files, not_attempted = survey(root)
    gen_files, gen_notes = generated(root, out / "generated") if with_generated else ([], [])
    sources = list(dict.fromkeys(main_files + gen_files + test_files))
    runner = out / "RunAll.kt"
    runner.write_text(RUNNER)
    dropped = {}
    for attempt in range(1, 9):
        shutil.rmtree(classes, ignore_errors=True)
        classes.mkdir()
        code, text = sh([kotlinc, "-nowarn", "-cp", cp, "-d", classes, runner, *sources], timeout=900)
        # kotlinc prints paths relative to the working directory, so normalise before comparing.
        errs = [(str((pathlib.Path.cwd() / f).resolve()), line, msg) for f, line, msg in re.findall(r"^(\S+\.kt):(\d+):\d+: error: (.*)$", text, re.M)]
        say(f"[compile attempt {attempt}] sources={len(sources)} exit={code} errors={len(errs)}")
        if code == 0:
            break
        bad = {}
        for f, line, msg in errs:
            bad.setdefault(pathlib.Path(f).resolve(), f"{line}: {msg}")
        if not bad or runner.resolve() in bad:
            raise RuntimeError("the compiler failed outside the project's files:\n" + text[-2000:])
        dropped.update(bad)
        sources = [s for s in sources if s.resolve() not in bad]
    else:
        raise RuntimeError("compilation did not converge")
    tests = [s for s in sources if "/src/test/" in s.as_posix() and TEST_ANNOTATION.search(s.read_text())]
    names = [f"{re.search(r'^package\s+([\w.]+)', t.read_text(), re.M).group(1)}.{t.stem}" for t in tests]
    code, text = sh([java, "-cp", classes.as_posix() + tc.os.pathsep + cp, "RunAll", *names], timeout=600)
    (out / "results.txt").write_text(text)
    m = re.search(r"SUMMARY run=(\d+) failed=(\d+) ignored=(\d+)", text)
    ran, failed = (int(m.group(1)), int(m.group(2))) if m else (0, 0)
    return {
        "compiled_main": len([s for s in sources if "/src/test/" not in s.as_posix()]), "test_classes": len(names),
        "dropped": dropped, "not_attempted": not_attempted, "gen_notes": gen_notes, "text": text, "ran": ran, "failed": failed,
        "declared": count_tests(root, "/src/test/"), "instrumented": count_tests(root, "androidTest"), "junit_exit": code,
    }


def verdict(r):
    if r["failed"] or r["ran"] == 0 or (r["junit_exit"] != 0 and not r["failed"]):
        return tc.FAIL
    incomplete = r["declared"] > r["ran"] or r["not_attempted"] or r["dropped"]
    return tc.PARTIAL if incomplete else tc.PASS


def report(r, root, say=print):
    rel = lambda f: f.relative_to(root).as_posix() if str(f).startswith(str(root)) else str(f)
    say("\n=== generated-from-real-code pieces ===")
    for n in r["gen_notes"]:
        say("  *", n) if False else say(f"  * {n}")
    say(f"\n=== COMPILED OK: {r['compiled_main']} main/generated files, {r['test_classes']} test classes ===")
    say("\n=== attempted but NOT compiled (the compiler's reason) ===")
    for f, why in sorted(r["dropped"].items()):
        say(f"  {rel(f)}  ->  {why[:120]}")
    say("\n=== NOT attempted: their imports need libraries this harness does not have ===")
    by_module = {}
    for f, imp in sorted(r["not_attempted"].items()):
        by_module.setdefault(rel(f).split("/src/")[0], []).append((rel(f), imp))
    for module, items in sorted(by_module.items()):
        say(f"  {module}: {len(items)} file(s), e.g. {items[0][0].rsplit('/', 1)[-1]} (imports {items[0][1]})")
    say("\n=== TEST RESULTS (real JUnit) ===")
    say(r["text"].strip())
    say("\n=== COVERAGE: what this run did NOT check ===")
    say(f"  unit-test methods declared in src/test: {r['declared']};  executed here: {r['ran']};  NOT executed: {max(r['declared'] - r['ran'], 0)}")
    say(f"  source/test files not attempted: {len(r['not_attempted'])};  dropped after failing to compile: {len(r['dropped'])}")
    say(f"  instrumented (androidTest) test methods: {r['instrumented']} - never run by this script")


def status_markdown(r, root):
    """Per-class table generated from this run (never edited by hand): what ran, what did not, and exactly why."""
    rel = lambda f: f.relative_to(root).as_posix()
    outcome = {}
    for line in r["text"].splitlines():
        m = re.match(r"^(PASS|FAIL)\s+(\S+)#", line)
        if m:
            c = outcome.setdefault(m.group(2), [0, 0])
            c[0 if m.group(1) == "PASS" else 1] += 1
    rows, totals = [], {"declared": 0, "passed": 0, "failed": 0, "not_run": 0}
    for p in sorted(root.rglob("*.kt")):
        s = p.as_posix()
        if "/build/" in s or not ("/src/test/" in s or "androidTest" in s):
            continue
        n = len(TEST_ANNOTATION.findall(p.read_text()))
        if not n:
            continue
        module = rel(p).split("/src/")[0]
        pkg = re.search(r"^package\s+([\w.]+)", p.read_text(), re.M).group(1)
        fq = f"{pkg}.{p.stem}"
        totals["declared"] += n
        if "androidTest" in s:
            status, why = "NOT EXECUTED", "instrumented test: needs a device or emulator"
            totals["not_run"] += n
        elif fq in outcome:
            ok, bad = outcome[fq]
            status, why = ("PASS" if not bad else "FAIL"), f"{ok} passed, {bad} failed"
            totals["passed"] += ok
            totals["failed"] += bad
            totals["not_run"] += max(n - ok - bad, 0)
        elif p in r["dropped"] or p.resolve() in {d.resolve() for d in r["dropped"]}:
            reason = next(v for d, v in r["dropped"].items() if d.resolve() == p.resolve())
            status, why = "NOT EXECUTED", "did not compile here: " + reason[:110]
            totals["not_run"] += n
        elif p in r["not_attempted"]:
            status, why = "NOT EXECUTED", f"needs a library this harness lacks (imports {r['not_attempted'][p]})"
            totals["not_run"] += n
        else:
            status, why = "NOT EXECUTED", "not part of this run"
            totals["not_run"] += n
        rows.append(f"| {module} | {p.stem} | {n} | {status} | {why} |")
    head = [
        "# Test status",
        "",
        "Generated by `scripts/partial_jvm_verify.py --write-status` from the run it describes; never edited by hand.",
        "A test is **PASS** only if it was executed and passed. Everything else is **NOT EXECUTED** (never counted as passing).",
        "",
        f"**{totals['declared']} test methods declared** (unit + instrumented): **{totals['passed']} executed and passed, {totals['failed']} failed, "
        f"{totals['not_run']} NOT executed.**",
        "",
        "| Module | Class | Methods | Status | Detail |",
        "|---|---|---:|---|---|",
    ]
    return "\n".join(head + rows) + "\n", totals


def self_test():
    """A tiny project with one passing test, one deliberately failing test and two files this harness cannot compile."""
    work = tc.temp_dir("flowreel-harness-selftest")
    if work.exists():
        shutil.rmtree(work)
    base = work / "proj/mod/src"
    for path, text in {
        "main/java/demo/Calc.kt": "package demo\nfun add(a: Int, b: Int) = a + b\n",
        "main/java/demo/UsesAndroid.kt": "package demo\nimport android.os.Bundle\nfun f(b: Bundle) = b\n",
        "test/java/demo/CalcTest.kt": "package demo\nimport org.junit.Assert.assertEquals\nimport org.junit.Test\n"
                                      "class CalcTest {\n  @Test fun passes() { assertEquals(3, add(1, 2)) }\n"
                                      "  @Test fun fails_on_purpose() { assertEquals(3, add(1, 1)) }\n}\n",
        "test/java/demo/AndroidTest.kt": "package demo\nimport android.os.Bundle\nimport org.junit.Test\nclass AndroidTest { @Test fun x() { Bundle() } }\n",
    }.items():
        (base / path).parent.mkdir(parents=True, exist_ok=True)
        (base / path).write_text(text)
    r = run(work / "proj", work / "out", tc.find_kotlinc(), with_generated=False, say=lambda *a: None)
    checks = [
        ("a passing test is reported PASS", "PASS  demo.CalcTest#passes" in r["text"]),
        ("a failing test is reported FAIL with its reason", "FAIL  demo.CalcTest#fails_on_purpose" in r["text"]),
        ("the failure sets the verdict to FAIL", verdict(r) == tc.FAIL),
        ("a file importing Android is listed as NOT attempted, not silently dropped", any(f.name == "UsesAndroid.kt" for f in r["not_attempted"])),
        ("a test file importing Android is listed too", any(f.name == "AndroidTest.kt" for f in r["not_attempted"])),
        ("declared vs executed is counted (3 declared, 2 ran)", (r["declared"], r["ran"]) == (3, 2)),
    ]
    # and with the failure removed, incomplete coverage must come out as PARTIAL, never PASS
    (base / "test/java/demo/CalcTest.kt").write_text("package demo\nimport org.junit.Assert.assertEquals\nimport org.junit.Test\nclass CalcTest {\n  @Test fun passes() { assertEquals(3, add(1, 2)) }\n}\n")
    r2 = run(work / "proj", work / "out2", tc.find_kotlinc(), with_generated=False, say=lambda *a: None)
    checks.append(("everything that ran passed but a file was not attempted -> PARTIAL, not PASS", verdict(r2) == tc.PARTIAL))
    ok = True
    for label, good in checks:
        print(f"{'ok  ' if good else 'FAIL'}  self-test: {label}")
        ok &= good
    shutil.rmtree(work, ignore_errors=True)
    return tc.result(tc.PASS if ok else tc.FAIL, "the harness's own self-test")


def main():
    if "--self-test" in sys.argv:
        return self_test()
    kotlinc = tc.find_kotlinc()
    out = pathlib.Path(tc.flag_value("--out") or tc.temp_dir("flowreel-jvmverify"))
    r = run(ROOT, out, kotlinc)
    report(r, ROOT)
    if tc.flag_value("--write-status"):
        md, totals = status_markdown(r, ROOT)
        pathlib.Path(tc.flag_value("--write-status")).write_text(md)
        print(f"\nwrote {tc.flag_value('--write-status')}: {totals}")
    v = verdict(r)
    if v == tc.FAIL:
        return tc.result(v, f"{r['failed']} of {r['ran']} executed test methods failed" if r["ran"] else "no test ran")
    return tc.result(v, f"{r['ran']} test methods executed and passed; {max(r['declared'] - r['ran'], 0)} of {r['declared']} declared unit-test methods "
                        f"were NOT executed, and {len(r['not_attempted'])} files were not attempted") if v == tc.PARTIAL else tc.result(v, f"all {r['ran']} test methods passed")


if __name__ == "__main__":
    sys.exit(tc.guarded(main))
