#!/usr/bin/env python3
"""
Approximates Dagger/Hilt's two most common build failures with a static check of the dependency graph:

  * MissingBinding  — something asks for a (type, qualifier) that nothing provides
  * DuplicateBindings — two providers for the same (type, qualifier)

Providers it sees: `@Provides` functions, `@Binds` functions, and every class with an `@Inject`/`@AssistedInject`
constructor. Consumers: those constructors' parameters (except `@Assisted`), `@Provides`/`@Binds` parameters, and
`@Inject lateinit var` fields. Hilt's built-ins (`@ApplicationContext Context`, `Application`, `SavedStateHandle`)
are known. `Provider<T>` / `Lazy<T>` are unwrapped.

LIMITS: it is a text-based approximation. It does not model scopes (a @Singleton depending on a ViewModel-scoped
thing), components, multibindings, assisted-factory generation, or generic variance, and it can be fooled by
unusual formatting. A clean result means "no missing or duplicate binding of the kinds it understands" — not
"Dagger will accept this".

    python3 scripts/hilt_graph_check.py              # exit 1 if a binding is missing or duplicated
    python3 scripts/hilt_graph_check.py --self-test  # prove it notices a removed provider
"""
import pathlib, re, shutil, sys, tempfile

import _toolchain as tc

ROOT = pathlib.Path(__file__).resolve().parent.parent
BUILTIN = {("Context", "ApplicationContext"), ("Application", ""), ("SavedStateHandle", ""), ("Context", "ActivityContext"),
           ("HiltWorkerFactory", "")}   # bound by androidx.hilt:hilt-work itself

def split_params(body):
    out, depth, cur = [], 0, ""
    for ch in body:
        if ch in "(<[": depth += 1
        elif ch in ")>]": depth -= 1
        if ch == "," and depth == 0: out.append(cur); cur = ""
        else: cur += ch
    if cur.strip(): out.append(cur)
    return [p.strip() for p in out if p.strip()]

def balanced(text, start):          # text[start] == "(" -> index just past the matching ")"
    depth, i = 0, start
    while i < len(text):
        depth += (text[i] == "(") - (text[i] == ")")
        i += 1
        if depth == 0: return i
    return len(text)

def norm_type(t):
    t = re.sub(r"@\w+(\([^)]*\))?\s*", "", t.strip())          # annotations inside the type
    t = t.replace("?", "").replace(" ", "")
    t = re.sub(r"\b(?:[a-z]\w*\.)+(?=[A-Z])", "", t)             # package qualifiers
    m = re.fullmatch(r"(?:Provider|Lazy)<(.+)>", t)
    return m.group(1) if m else t

def qualifiers(annots, qual_names):
    found = []
    for name, arg in re.findall(r"@(\w+)(?:\(([^)]*)\))?", annots):
        if name in qual_names:
            found.append(name + (f"({arg.strip()})" if arg and name == "Named" else ""))
    return ",".join(sorted(found))

def analyse(root):
    files = {p: p.read_text() for p in root.rglob("*.kt") if "/build/" not in p.as_posix() and "/src/test/" not in p.as_posix() and "androidTest" not in p.as_posix()}
    qual_names = {"Named", "ApplicationContext", "ActivityContext"}
    for t in files.values():
        qual_names |= set(re.findall(r"@Qualifier[\s\S]{0,80}?annotation class (\w+)", t))
    provided, needs = {}, []          # key -> [where]; needs: (key, where)
    abstract_returns = {}             # `abstract fun videoDao(): VideoDao`  ->  {"videoDao": "VideoDao"}
    for t in files.values():
        for name, ret in re.findall(r"abstract\s+fun\s+(\w+)\s*\(\s*\)\s*:\s*([\w.<>?]+)", t):
            abstract_returns[name] = norm_type(ret)
    def provide(key, where): provided.setdefault(key, []).append(where)

    def parse_param(prm):
        m = re.match(r"((?:@\w+(?:\([^)]*\))?\s*)*)(?:(?:private|internal|public|protected)\s+)?(?:val|var)?\s*(\w+)\s*:\s*(.+?)(?:\s*=.*)?$", prm, re.S)
        if not m: return None
        annots, _, ty = m.groups()
        if "@Assisted" in annots: return None
        return (norm_type(ty), qualifiers(annots, qual_names))

    for path, t in files.items():
        rel = path.relative_to(root).as_posix()
        # classes with an injectable constructor provide themselves and need their parameters
        for m in re.finditer(r"class\s+(\w+)\s*(?:<[^>]*>)?\s*(?:@\w+\s*)*@(?:Inject|AssistedInject)\s+constructor\s*\(", t):
            end = balanced(t, m.end() - 1)
            provide((m.group(1), ""), f"{rel} (@Inject class)")
            for prm in split_params(t[m.end():end - 1]):
                k = parse_param(prm)
                if k: needs.append((k, f"{rel}: {m.group(1)}({prm.split(':')[0].strip()[-30:]}...)"))
        # @Provides / @Binds
        for m in re.finditer(r"((?:@\w+(?:\([^)]*\))?\s*|(?:abstract|open|internal|public|private)\s+)+)fun\s+(\w+)\s*\(", t):
            annots = m.group(1)
            if "@Provides" not in annots and "@Binds" not in annots: continue
            pend = balanced(t, m.end() - 1)
            ret = re.match(r"\s*:\s*([^={\n]+)", t[pend:])
            if ret:
                rtype = norm_type(ret.group(1))
            else:   # inferred return type (Kotlin allows it, and so does Dagger): resolve `= something.name()`
                inferred = re.match(r"\s*=\s*\w+\.(\w+)\(\)", t[pend:])
                rtype = abstract_returns.get(inferred.group(1)) if inferred else None
            if not rtype:
                print(f"  note: cannot determine the return type of {rel}: {m.group(2)}() - not modelled"); continue
            provide((rtype, qualifiers(annots, qual_names)), f"{rel}: {m.group(2)}()")
            for prm in split_params(t[m.end():pend - 1]):
                k = parse_param(prm)
                if k: needs.append((k, f"{rel}: {m.group(2)}({prm.split(':')[0].strip()[-30:]})"))
        # field injection
        for m in re.finditer(r"((?:@\w+(?:\([^)]*\))?\s*)*)@Inject\s+lateinit\s+var\s+(\w+)\s*:\s*([^\n=]+)", t):
            needs.append(((norm_type(m.group(3)), qualifiers(m.group(1), qual_names)), f"{rel}: field {m.group(2)}"))
    return provided, needs

def main(root=ROOT):
    provided, needs = analyse(root)
    missing = {}
    for key, where in needs:
        if key in provided or key in BUILTIN: continue
        missing.setdefault(key, []).append(where)
    dups = {k: v for k, v in provided.items() if len(v) > 1}
    print(f"bindings found: {len(provided)}; dependencies checked: {len(needs)}")
    for (ty, q), wheres in sorted(missing.items()):
        print(f"  MISSING BINDING: {ty}{' with qualifier ' + q if q else ''}\n      needed by: {wheres[0]}" + (f"  (+{len(wheres)-1} more)" if len(wheres) > 1 else ""))
    for (ty, q), wheres in sorted(dups.items()):
        print(f"  DUPLICATE BINDING: {ty}{' [' + q + ']' if q else ''} provided by {wheres}")
    print(f"missing: {len(missing)}; duplicated: {len(dups)}")
    return 1 if (missing or dups) else 0

def self_test():
    tmp = pathlib.Path(tempfile.mkdtemp()) / "copy"
    shutil.copytree(ROOT, tmp, ignore=shutil.ignore_patterns(".git", "build", ".gradle"))
    f = tmp / "app/src/main/java/com/flowreel/app/di/NetworkConfigModule.kt"
    t = f.read_text()
    new = re.sub(r"@Provides\s*@Named\(\"demoMode\"\)\s*fun provideDemoMode\(\): Boolean = BuildConfig.DEMO_MODE", "", t)
    assert new != t, "self-test fixture drifted"
    f.write_text(new)
    provided, needs = analyse(tmp)
    hit = any(k == ("Boolean", 'Named("demoMode")') and k not in provided for k, _ in needs)
    print(f"{'ok  ' if hit else 'FAIL'}  self-test: removing the @Named(\"demoMode\") provider {'is reported as a missing binding' if hit else 'WAS NOT DETECTED'}")
    shutil.rmtree(tmp.parent, ignore_errors=True)
    return 0 if hit else 1

if __name__ == "__main__":
    if "--self-test" in sys.argv:
        sys.exit(tc.result(tc.PASS if self_test() == 0 else tc.FAIL, "the script's own self-test"))
    rc = main()
    sys.exit(tc.result(tc.PASS if rc == 0 else tc.FAIL, "no missing or duplicate binding of the kinds modelled (a text-based approximation of Dagger)" if rc == 0 else "missing or duplicate binding(s)"))
