#!/usr/bin/env python3
"""
Summarises the JUnit XML that Gradle writes (`**/build/test-results/**/TEST-*.xml`) into Pass/Fail counts.

It reports only what Gradle actually wrote. With no reports it says "no tests were executed" and exits 2 (SKIPPED /
NOT VERIFIED) - it never prints a table of zeros that could be mistaken for a pass. Skipped tests (for example a
migration test whose schema JSON is not committed yet) are counted as SKIPPED, never as passed.

    python3 scripts/summarize_junit.py [project-root]      # 0 all passed, 1 failures, 2 nothing ran
    python3 scripts/summarize_junit.py --self-test
"""
import pathlib
import shutil
import sys
import xml.etree.ElementTree as ET

import _toolchain as tc


def summarize(root):
    files = sorted(root.glob("**/build/test-results/**/TEST-*.xml"))
    if not files:
        print("NO TEST REPORTS FOUND - no tests were executed.")
        return tc.result(tc.SKIPPED, "no test reports exist, so nothing was verified")
    rows, failures = [], []
    total = {"tests": 0, "failed": 0, "skipped": 0}
    for f in files:
        suite = ET.parse(f).getroot()
        tests = int(suite.get("tests", 0))
        bad = int(suite.get("failures", 0)) + int(suite.get("errors", 0))
        skipped = int(suite.get("skipped", 0))
        module = f.as_posix().split("/build/")[0].lstrip("./") or "."
        rows.append((module, suite.get("name", f.stem), tests, tests - bad - skipped, bad, skipped))
        total["tests"] += tests
        total["failed"] += bad
        total["skipped"] += skipped
        for case in suite.findall("testcase"):
            for kind in ("failure", "error"):
                node = case.find(kind)
                if node is not None:
                    failures.append((suite.get("name"), case.get("name"), (node.get("message") or node.text or "").strip().splitlines()[0][:160]))
    print("| Module | Class | Tests | Passed | Failed | Skipped |\n|---|---|---:|---:|---:|---:|")
    for module, name, tests, passed, bad, skipped in rows:
        print(f"| {module} | {name} | {tests} | {passed} | {bad} | {skipped} |")
    passed = total["tests"] - total["failed"] - total["skipped"]
    print(f"\n**Total: {total['tests']} tests, {passed} passed, {total['failed']} failed, {total['skipped']} skipped**")
    if failures:
        print("\nFailures:")
        for cls, name, msg in failures:
            print(f"- `{cls}` / `{name}`: {msg}")
    if total["failed"]:
        return tc.result(tc.FAIL, f"{total['failed']} test(s) failed")
    if total["skipped"]:
        return tc.result(tc.PARTIAL, f"{passed} passed, {total['skipped']} SKIPPED (a skipped test is not a pass)")
    return tc.result(tc.PASS, f"{passed} tests passed")


def self_test():
    work = tc.temp_dir("flowreel-junit-selftest")
    shutil.rmtree(work, ignore_errors=True)

    def suite(d, name, body, **attrs):
        out = work / d / "build/test-results/test"
        out.mkdir(parents=True, exist_ok=True)
        a = " ".join(f'{k}="{v}"' for k, v in attrs.items())
        (out / f"TEST-{name}.xml").write_text(f'<testsuite name="{name}" {a}>{body}</testsuite>')

    import contextlib
    import io

    def run(root):
        buf = io.StringIO()
        with contextlib.redirect_stdout(buf):
            code = summarize(root)
        return code, buf.getvalue()

    (work / "empty").mkdir(parents=True)
    code_empty, _ = run(work / "empty")
    suite("ok", "A", "", tests=2, failures=0, errors=0, skipped=0)
    code_pass, _ = run(work / "ok")
    suite("mixed", "B", '<testcase name="boom"><failure message="expected 1 but was 2"/></testcase>', tests=3, failures=1, errors=0, skipped=1)
    code_fail, text = run(work / "mixed")
    suite("skips", "C", "", tests=4, failures=0, errors=0, skipped=2)
    code_partial, _ = run(work / "skips")
    checks = [("no reports at all -> SKIPPED, not a table of zeros", code_empty == tc.SKIPPED),
              ("all passing -> PASS", code_pass == tc.PASS),
              ("a failure -> FAIL, with its message listed", code_fail == tc.FAIL and "expected 1 but was 2" in text),
              ("totals are tests minus failed minus skipped (3 tests, 1 failed, 1 skipped -> 1 passed)", "3 tests, 1 passed, 1 failed, 1 skipped" in text),
              ("skipped tests are never counted as passed -> PARTIAL", code_partial == tc.PARTIAL)]
    ok = True
    for label, good in checks:
        print(f"{'ok  ' if good else 'FAIL'}  self-test: {label}")
        ok &= good
    shutil.rmtree(work, ignore_errors=True)
    return tc.result(tc.PASS if ok else tc.FAIL, "the script's own self-test")


if __name__ == "__main__":
    sys.exit(self_test() if "--self-test" in sys.argv else summarize(pathlib.Path(sys.argv[1] if len(sys.argv) > 1 else ".")))
