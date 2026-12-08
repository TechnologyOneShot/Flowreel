# Verification scripts

None of these is a substitute for `./gradlew` — they exist to check what can be checked without the Android SDK and to make
sure that what could **not** be checked is never reported as a pass.

## One protocol

Every script ends with a line starting `RESULT:` and exits with:

| Exit | Meaning |
|---:|---|
| **0** | **PASS** — everything the script checks was run, and passed |
| **1** | **FAIL** — something was checked and is wrong |
| **2** | **SKIPPED / NOT VERIFIED** — a prerequisite is missing (compiler, jars, Python package, network). The check did **not** run. |
| **3** | **PARTIAL** — what ran passed, but coverage is incomplete by design; the output lists what was not run |

CI treats anything but 0 as a failure of that step. Treat 2 and 3 as "not verified", never as green.

## The scripts

| Script | What it checks | Needs | Self-test |
|---|---|---|---|
| `static_checks.py` | Balanced braces, imports resolve, module dependencies are declared, demo assets exist | Python 3 | `--self-test` |
| `room_sql_check.py` | Every Room `@Query` and migration statement in real SQLite against the entity schema | Python 3 | `--self-test` |
| `hilt_graph_check.py` | Missing/duplicate Dagger bindings (text-based approximation) | Python 3 | `--self-test` |
| `build_config_check.py` | Catalog aliases, placeholder rules in sync, Room schema export wired, `android:exported`, resource references | Python 3.11+ | `--self-test` |
| `syntax_check.py` | Every `.kt` file parses with a real Kotlin grammar | `pip install -r scripts/requirements.txt` | `--self-test` |
| `undefined_symbols.py` | Names used but declared nowhere, via the real Kotlin compiler, vs a reviewed baseline | Kotlin 2.x compiler, JDK | `--self-test` |
| `partial_jvm_verify.py` | Compiles and runs every test that needs only the standard library; **lists what it did not run** | Kotlin 2.x compiler, JDK, JUnit/Truth/Guava jars | `--self-test` |
| `compile_diff_triage.py` | Compiles an old and a new tree with the real compiler and lists the new error messages that do not come from missing libraries (suspend misuse, wrong parameters of project functions, ...). Always PARTIAL here: the cascades must be read by a person | Kotlin 2.x compiler, JDK | `--self-test` |
| `config_parity_check.py` | The backend-config rules in `app/build.gradle.kts` (lifted out and compiled) decide identically to `BackendConfig` on a table of 33 URLs | Kotlin 2.x compiler, JDK | `--self-test` |
| `summarize_junit.py` | Pass/fail counts from Gradle's JUnit XML; a skipped test is never a pass | Python 3 | `--self-test` |
| `verify_apis.py` | The external-library APIs the new Android code uses (Media3 listener, OkHttp/MockWebServer calls, AndroidX window-insets/BackHandler/LifecycleResumeEffect) exist, by reading the libraries' own source on GitHub. EXACT = at the pinned tag, MAIN = only on the main branch. Always PARTIAL here (Room 2.x source is not reachable) | network | — |
| `verify_versions.py` | Version-catalog entries that live on GitHub exist; always PARTIAL (AndroidX is on Google Maven only) | network | — (it only reads) |
| `verify_on_device.sh` | The full build, tests, lint and an emulator/device smoke run | JDK 17+, Android SDK 36, a device | — |
| `device_smoke.sh` | The on-device part of the above, also used by CI | `adb`, a device or emulator | fake-`adb` scenarios |

## Finding the tools (no paths are hard-coded)

* **Kotlin compiler (2.x):** `--kotlinc PATH`, `$KOTLINC`, `$KOTLIN_HOME/bin`, `kotlinc` on `PATH`, then a few common install
  directories. A Kotlin 1.x compiler is rejected with a message — its diagnostics differ.
* **JUnit / Truth / Guava jars:** `$FLOWREEL_TEST_JARS` (files or directories, separated by your OS's path separator), then
  `/usr/share/java`, `~/.m2`, the Gradle cache and `scripts/.jars/`. Linux: `apt-get install junit4 libtruth-java libguava-java
  libhamcrest-java libatinject-jsr330-api-java`. Any OS: download `junit:junit:4.13.2`, `org.hamcrest:hamcrest-core:1.3`,
  `com.google.truth:truth`, `com.google.guava:guava` from Maven Central into one directory.
* **Python packages:** `python3 -m venv scripts/.venv && scripts/.venv/bin/pip install -r scripts/requirements.txt`
  (Windows: `scripts\.venv\Scripts\pip`). Versions are pinned.

All paths are built with `pathlib` and classpaths with `os.pathsep`, so the scripts are not tied to Linux; they have only been
run on Linux, though — Windows and macOS are untested.

## Generated files

`__pycache__/`, `*.pyc` and `scripts/.venv/` are git-ignored and are not shipped in the project ZIP.
