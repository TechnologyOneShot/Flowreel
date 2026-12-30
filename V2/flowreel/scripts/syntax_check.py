#!/usr/bin/env python3
"""
Parses every Kotlin file with a real grammar (tree-sitter-kotlin) and reports syntax errors.

This is a SYNTAX check only - it knows nothing about types, imports or whether a function exists. It is stricter than
counting braces: it understands the grammar. Known limitation, verified with minimal snippets: this grammar cannot parse
an annotated function type such as `@Composable () -> Unit` (valid Kotlin; the Compose idiom), so that annotation is
blanked out before parsing.

    python3 -m venv scripts/.venv && scripts/.venv/bin/pip install -r scripts/requirements.txt
    scripts/.venv/bin/python scripts/syntax_check.py [--self-test]

Without the pinned packages it exits 2 (SKIPPED / NOT VERIFIED) - it never reports a pass for files it did not parse.
"""
import pathlib
import re
import sys

import _toolchain as tc

ROOT = pathlib.Path(__file__).resolve().parent.parent
ANNOTATED_FN_TYPE = re.compile(rb"@\w+\s+(?=(?:[\w.]+\.)?\()")   # `@Composable () ->`, `@Composable RowScope.() ->`


def load_parser():
    try:
        from tree_sitter_language_pack import get_parser
    except ImportError as e:
        raise tc.Skipped("the Python package `tree-sitter-language-pack` is not installed. Run: python3 -m venv scripts/.venv && "
                         "scripts/.venv/bin/pip install -r scripts/requirements.txt  (then use scripts/.venv/bin/python)") from e
    return get_parser("kotlin")


def errors(node, src, out):
    if node.type == "ERROR" or node.is_missing:
        out.append((node.start_point[0] + 1, node.start_point[1] + 1, src[node.start_byte:node.end_byte][:80].decode("utf8", "replace").replace("\n", " ")))
        return
    for child in node.children:
        errors(child, src, out)


def syntax_errors(parser, raw):
    src = ANNOTATED_FN_TYPE.sub(lambda m: b" " * len(m.group(0)), raw)   # same length, so line numbers stay true
    out = []
    errors(parser.parse(src).root_node, src, out)
    return out


def self_test():
    parser = load_parser()
    good = b"package p\nfun f(x: Int): Int { return x + 1 }\nval g: @Composable () -> Unit = {}\n"
    bad = b"package p\nfun f(x: Int { return x\n"
    checks = [("valid Kotlin has no errors", not syntax_errors(parser, good)),
              ("an annotated function type (the Compose idiom) is accepted", not syntax_errors(parser, b"val g: @Composable () -> Unit = {}\n")),
              ("a missing parenthesis and brace are reported", bool(syntax_errors(parser, bad)))]
    ok = True
    for label, good_ in checks:
        print(f"{'ok  ' if good_ else 'FAIL'}  self-test: {label}")
        ok &= good_
    return tc.result(tc.PASS if ok else tc.FAIL, "the script's own self-test")


def main():
    parser = load_parser()
    bad, count = {}, 0
    for p in sorted(ROOT.rglob("*.kt")):
        if "/build/" in p.as_posix():
            continue
        count += 1
        out = syntax_errors(parser, p.read_bytes())
        if out:
            bad[p.relative_to(ROOT).as_posix()] = out
    print(f"{count} Kotlin files parsed; {len(bad)} with syntax errors")
    for f, errs in bad.items():
        print(f"  {f}")
        for line, col, snippet in errs[:3]:
            print(f"      {line}:{col}  {snippet}")
    if bad:
        return tc.result(tc.FAIL, f"{len(bad)} file(s) with syntax errors")
    return tc.result(tc.PASS, f"all {count} Kotlin files parse (syntax only: no types, no imports)")


if __name__ == "__main__":
    sys.exit(tc.guarded(self_test if "--self-test" in sys.argv else main))
