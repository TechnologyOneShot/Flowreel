#!/usr/bin/env python3
"""
The backend-configuration rules exist twice: `BackendConfig` (Kotlin, used by the app at start-up and unit-tested) and a
copy inside app/build.gradle.kts (used at build time, where nothing can be unit-tested). This script lifts the pure-Kotlin
part of the Gradle copy out of the build script, compiles it with the real Kotlin compiler, and runs BOTH on the same
table of URLs. Any URL on which they disagree - "is it a placeholder?", "is it a valid API base URL?", "is it a valid
issuer?" - is a FAIL.

What it proves: the two copies decide identically on that table, and the Gradle copy's logic type-checks and runs.
What it does NOT prove: that the surrounding Gradle script works. The lifted code is compiled as ORDINARY Kotlin, so it cannot see
Kotlin-DSL-specific problems - e.g. the `java` extension shadowing `java.net.URI`, which broke the real build. Only a real Gradle run can.

    python3 scripts/config_parity_check.py [--self-test]      # needs a Kotlin 2.x compiler; exit 2 without one
"""
import pathlib
import re
import shutil
import subprocess
import sys

import _toolchain as tc

ROOT = pathlib.Path(__file__).resolve().parent.parent
URLS = [
    "https://api.flowreel.example.com/v1/", "https://example.com/", "https://auth.example.org/", "https://a.b.example.net/x/",
    "https://api.myapp.example/", "https://api.myapp.test/", "https://api.myapp.invalid/",
    "https://api.myexample.company/v1/", "https://example.community/", "https://notexample.com/v1/", "https://api.example.com.evil.io/",
    "https://api.real-service.io/v1/?ref=example.com", "https://api.real-service.io/example.com/",
    "https://api.real-service.io/v1/", "https://api.real-service.io:8443/", "https://api.real-service.io/v1", "https://api.real-service.io",
    "http://api.real-service.io/v1/", "http://10.0.2.2:8080/v1/", "http://localhost:3000/", "http://127.0.0.1/", "ftp://files.real-service.io/",
    "HTTPS://API.EXAMPLE.COM/", "  https://api.real-service.io/v1/ ", "https://api.real service.io/", "https://", "not a url", "", "   ",
    "https://user:pw@api.real-service.io/v1/", "https://api.real-service.io/v1/#frag", "https://[::1]/v1/", "https://api.real-service.io:99999/v1/",
]


def gradle_region(text):
    s = text.index("val reservedPlaceholderDomains")
    e = text.index("run {\n    val problems = backendUrlProblems")
    return text[s:e]


def parity(gradle_text, kotlinc, work):
    shutil.rmtree(work, ignore_errors=True)
    work.mkdir(parents=True)
    (work / "G.kt").write_text("import java.net.URI\n\nobject G {\n" + gradle_region(gradle_text) + "\n}\n")
    cases = ",\n".join('        "' + u.replace("\\", "\\\\").replace('"', '\\"') + '"' for u in URLS)
    (work / "Main.kt").write_text(
        "import com.flowreel.core.common.config.BackendConfig\n\nfun main() {\n    val cases = listOf(\n" + cases + ",\n    )\n"
        "    for (u in cases) {\n"
        "        val p1 = G.isPlaceholderUrl(u); val p2 = BackendConfig.isPlaceholderUrl(u)\n"
        "        val a1 = G.backendUrlProblems(\"x\", u, true).isEmpty(); val a2 = BackendConfig.problemsWith(\"x\", u, true, true).isEmpty()\n"
        "        val i1 = G.backendUrlProblems(\"x\", u, false).isEmpty(); val i2 = BackendConfig.problemsWith(\"x\", u, false, true).isEmpty()\n"
        "        println((if (p1 == p2 && a1 == a2 && i1 == i2) \"SAME \" else \"DIFF \") + \"[\" + u + \"] placeholder=\" + p1 + \"/\" + p2 + \" api=\" + a1 + \"/\" + a2 + \" issuer=\" + i1 + \"/\" + i2)\n"
        "    }\n}\n")
    libs = tc.kotlin_libs(kotlinc)
    classes = work / "classes"
    classes.mkdir()
    src = ROOT / "core/common/src/main/java/com/flowreel/core/common/config/BackendConfig.kt"
    c = subprocess.run([str(kotlinc), "-nowarn", "-cp", tc.classpath(libs), "-d", str(classes), str(src), str(work / "G.kt"), str(work / "Main.kt")],
                       capture_output=True, text=True, timeout=600)
    if c.returncode != 0:
        raise RuntimeError("the lifted Gradle code does not compile:\n" + (c.stdout + c.stderr)[-1500:])
    r = subprocess.run([tc.find_java(), "-cp", tc.classpath([classes], libs), "MainKt"], capture_output=True, text=True, timeout=120)
    return r.stdout.splitlines()


def main():
    kotlinc = tc.find_kotlinc()
    lines = parity((ROOT / "app/build.gradle.kts").read_text(), kotlinc, tc.temp_dir("flowreel-config-parity"))
    diffs = [l for l in lines if l.startswith("DIFF")]
    for l in diffs:
        print(l)
    print(f"{len(lines)} URLs compared; {len(diffs)} disagree")
    if diffs or len(lines) != len(URLS):
        return tc.result(tc.FAIL, "the Gradle copy and BackendConfig decide differently")
    return tc.result(tc.PASS, "both copies agree on every URL; the Gradle copy compiles and runs (the rest of the Gradle script is not exercised)")


def self_test():
    kotlinc = tc.find_kotlinc()
    text = (ROOT / "app/build.gradle.kts").read_text()
    assert '".invalid"' in text
    broken = parity(text.replace('".invalid"', '".invalidx"', 1), kotlinc, tc.temp_dir("flowreel-config-parity-st"))
    ok = any(l.startswith("DIFF") for l in broken)
    print(f"{'ok  ' if ok else 'FAIL'}  self-test: changing one reserved suffix in the Gradle copy is detected as a disagreement")
    return tc.result(tc.PASS if ok else tc.FAIL, "the script's own self-test")


if __name__ == "__main__":
    sys.exit(tc.guarded(self_test if "--self-test" in sys.argv else main))
