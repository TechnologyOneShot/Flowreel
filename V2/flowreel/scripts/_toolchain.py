"""
Shared by the verification scripts: how they find their tools, and ONE exit-code protocol, so that a check which
could not run can never be mistaken for a check that passed.

    exit 0  PASS     everything this script checks was run, and passed
    exit 1  FAIL     something was checked and is wrong
    exit 2  SKIPPED  a prerequisite is missing (compiler, jars, a Python package, the network): the check DID NOT
                     RUN. This is "NOT VERIFIED" and must never be read as a pass.
    exit 3  PARTIAL  what ran passed, but coverage is incomplete by design (the JVM harness cannot compile Android
                     code); the output lists exactly what was not run

Every script ends by printing a line that starts with `RESULT:`.

Tools are located, never assumed:
    Kotlin compiler (2.x)   --kotlinc PATH | $KOTLINC | $KOTLIN_HOME/bin | PATH | a few common install dirs
    JUnit/Truth/... jars    $FLOWREEL_TEST_JARS (files or directories, separated by the OS path separator) |
                            /usr/share/java | ~/.m2 | ~/.gradle caches | scripts/.jars
Paths are joined with os.pathsep and handled with pathlib, so the scripts work on Linux, macOS and Windows.
"""
import os
import pathlib
import re
import shutil
import subprocess
import sys
import tempfile

PASS, FAIL, SKIPPED, PARTIAL = 0, 1, 2, 3
_NAMES = {PASS: "PASS", FAIL: "FAIL", SKIPPED: "SKIPPED (NOT VERIFIED)", PARTIAL: "PARTIAL"}
HERE = pathlib.Path(__file__).resolve().parent


class Skipped(Exception):
    """A prerequisite is missing, so the check did not run."""


def result(code, detail=""):
    """Print the closing `RESULT:` line and hand back the exit code."""
    print(f"RESULT: {_NAMES[code]}" + (f" - {detail}" if detail else ""))
    return code


def guarded(main):
    """Run `main()` -> exit code; a missing prerequisite becomes SKIPPED instead of a traceback or a false pass."""
    try:
        return main()
    except Skipped as e:
        print(f"SKIPPED: {e}")
        return result(SKIPPED, "a prerequisite is missing, so this check did not run")


def flag_value(name, argv=None):
    argv = sys.argv if argv is None else argv
    return argv[argv.index(name) + 1] if name in argv and argv.index(name) + 1 < len(argv) else None


def temp_dir(name):
    return pathlib.Path(tempfile.gettempdir()) / name


def _exe(name):
    return name + (".bat" if os.name == "nt" else "")


def _kotlinc_version(path):
    try:
        out = subprocess.run([str(path), "-version"], capture_output=True, text=True, timeout=120)
    except (OSError, subprocess.SubprocessError):
        return None
    m = re.search(r"kotlinc(?:-jvm)? (\d+)\.(\d+)", out.stdout + out.stderr)
    return (int(m.group(1)), int(m.group(2))) if m else None


def find_kotlinc(explicit=None):
    """The Kotlin 2.x compiler, or Skipped with exactly what was looked at. (Kotlin 1.x prints different diagnostics.)"""
    candidates = [explicit or flag_value("--kotlinc"), os.environ.get("KOTLINC")]
    if os.environ.get("KOTLIN_HOME"):
        candidates.append(str(pathlib.Path(os.environ["KOTLIN_HOME"]) / "bin" / _exe("kotlinc")))
    candidates.append(shutil.which("kotlinc"))
    candidates += ["/opt/kotlinc/bin/kotlinc", str(pathlib.Path.home() / ".sdkman/candidates/kotlin/current/bin/kotlinc"),
                   "/usr/local/kotlinc/bin/kotlinc", r"C:\kotlinc\bin\kotlinc.bat"]
    notes = []
    for c in filter(None, candidates):
        p = pathlib.Path(c)
        if not p.exists():
            continue
        v = _kotlinc_version(p)
        if v is None:
            notes.append(f"{p}: could not run `-version`")
        elif v[0] < 2:
            notes.append(f"{p}: is Kotlin {v[0]}.{v[1]}, 2.x is required")
        else:
            return p.resolve()
    raise Skipped("no Kotlin 2.x compiler found. Set KOTLINC=/path/to/kotlinc (or KOTLIN_HOME), pass --kotlinc PATH, or put it on PATH "
                  "(download: https://github.com/JetBrains/kotlin/releases)." + (" Looked at: " + "; ".join(notes) if notes else ""))


def kotlin_libs(kotlinc):
    """kotlin-stdlib and kotlinx-coroutines from the compiler distribution."""
    lib = kotlinc.parent.parent / "lib"
    jars = [lib / "kotlin-stdlib.jar", lib / "kotlinx-coroutines-core-jvm.jar"]
    missing = [j.name for j in jars if not j.exists()]
    if missing:
        raise Skipped(f"{lib} lacks {', '.join(missing)}; use a full Kotlin compiler distribution (not a package that omits them).")
    return jars


def find_java():
    java = shutil.which("java")
    if not java:
        raise Skipped("no `java` on PATH (JDK 17 or newer is required to run the tests).")
    return java


# (label, file-name regex, required?)
_JAR_WANTED = [
    ("junit", r"^junit4?(-4[\d.]*)?\.jar$", True),
    ("hamcrest-core", r"^hamcrest(-core)?(-[\d.]+)?\.jar$", True),
    ("truth", r"^truth(-\d[\d.]*)?\.jar$", True),
    ("guava", r"^guava(-\d[\d.]*(-jre)?)?\.jar$", True),
    ("failureaccess", r"^failureaccess(-[\d.]+)?\.jar$", False),
    ("javax.inject", r"^(atinject[\w.-]*|javax\.inject(-\d+)?)\.jar$", False),
    ("error-prone-annotations", r"^error_prone_annotations(-[\d.]+)?\.jar$", False),
    ("checker-qual", r"^checker-qual(-[\d.]+)?\.jar$", False),
]


def _jar_roots():
    roots = [pathlib.Path(r) for r in os.environ.get("FLOWREEL_TEST_JARS", "").split(os.pathsep) if r]
    roots += [pathlib.Path("/usr/share/java"), pathlib.Path.home() / ".m2/repository",
              pathlib.Path.home() / ".gradle/caches/modules-2/files-2.1", HERE / ".jars"]
    return [r for r in roots if r.exists()]


def find_test_jars():
    """(jars, notes): the JUnit/Truth/Guava stack. Raises Skipped when a required jar cannot be found."""
    roots = _jar_roots()
    found, missing = [], []
    for label, pattern, required in _JAR_WANTED:
        rx, hit = re.compile(pattern), None
        for root in roots:
            hit = root if root.is_file() and rx.match(root.name) else next((p for p in (root.rglob("*.jar") if root.is_dir() else []) if rx.match(p.name)), None)
            if hit:
                break
        if hit:
            found.append(hit)
        elif required:
            missing.append(label)
    if missing:
        raise Skipped(f"missing test jars: {', '.join(missing)}. Linux: apt-get install junit4 libtruth-java libguava-java libhamcrest-java. "
                      "Any OS: put the jars (Maven Central: junit:junit:4.13.2, org.hamcrest:hamcrest-core:1.3, com.google.truth:truth, "
                      "com.google.guava:guava) in a directory and set FLOWREEL_TEST_JARS to it.")
    return found, [str(r) for r in roots]


def classpath(*jar_lists):
    return os.pathsep.join(str(j) for jars in jar_lists for j in jars)
