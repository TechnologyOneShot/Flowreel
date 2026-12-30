#!/usr/bin/env python3
"""
Validates every Room `@Query` against the schema declared by the `@Entity` classes, using the REAL SQLite
engine (Python's built-in sqlite3) — which is what Room's own compile-time verifier uses. A misspelt column or
table in a query would otherwise fail the first Gradle build (KSP) with a Room error.

How: build the schema from the entities (table name, column names, affinity, NOT NULL, primary key), then
`EXPLAIN <query>` each `@Query` with `:param` replaced by `?`. SQLite compiles the statement without running it,
so "no such table/column" and syntax errors surface. Migrations' `execSQL` statements are syntax-checked too.

LIMITS: it does NOT check that a query's result columns fit the return type (Room checks that too), nor Room's
own annotation rules, nor `@Relation`/`@Embedded` expansion (both are reported if found, not guessed at).

    python3 scripts/room_sql_check.py
"""
import pathlib, re, sqlite3, sys

import _toolchain as tc

ROOT = pathlib.Path(__file__).resolve().parent.parent
DB = ROOT / "core/database/src/main/java"
AFFINITY = {"Long": "INTEGER", "Int": "INTEGER", "Short": "INTEGER", "Byte": "INTEGER", "Boolean": "INTEGER",
            "Float": "REAL", "Double": "REAL", "String": "TEXT", "ByteArray": "BLOB"}

def split_params(body):
    out, depth, cur = [], 0, ""
    for ch in body:
        if ch in "(<[": depth += 1
        elif ch in ")>]": depth -= 1
        if ch == "," and depth == 0: out.append(cur); cur = ""
        else: cur += ch
    if cur.strip(): out.append(cur)
    return [p.strip() for p in out if p.strip()]

def entities():
    found = {}
    for p in sorted(DB.rglob("*.kt")):
        t = p.read_text()
        for m in re.finditer(r"@Entity\(([^)]*(?:\([^)]*\)[^)]*)*)\)\s*(?:@\w+(?:\([^)]*\))?\s*)*data class (\w+)\(", t):
            args, cls = m.group(1), m.group(2)
            tn = re.search(r'tableName\s*=\s*"([^"]+)"', args)
            table = tn.group(1) if tn else cls
            i = m.end(); depth = 1; j = i
            while depth:
                depth += (t[j] == "(") - (t[j] == ")"); j += 1
            cols = []
            for prm in split_params(t[i:j - 1]):
                if "@Ignore" in prm or "@Embedded" in prm:
                    print(f"  note: {cls}: skipping {prm[:40]!r} (@Ignore/@Embedded not modelled)"); continue
                nm = re.search(r"\b(?:val|var)\s+(\w+)\s*:\s*([\w.]+)(<[^=]*?>)?(\?)?", prm)
                if not nm: print(f"  WARNING: could not parse parameter {prm[:60]!r} in {cls}"); continue
                ci = re.search(r'@ColumnInfo\([^)]*name\s*=\s*"([^"]+)"', prm)
                cols.append((ci.group(1) if ci else nm.group(1), AFFINITY.get(nm.group(2), "TEXT"), bool(nm.group(4)), "@PrimaryKey" in prm))
            found[table] = (cls, cols, args)
    return found

def ddl(table, cols, args):
    pks = [c for c, _, _, pk in cols if pk]
    comp = re.search(r"primaryKeys\s*=\s*\[([^\]]*)\]", args)
    lines = [f'"{c}" {ty}' + ("" if null else " NOT NULL") for c, ty, null, pk in cols]
    if comp: lines.append("PRIMARY KEY(" + ", ".join(x.strip().strip('"') for x in comp.group(1).split(",")) + ")")
    elif pks: lines.append("PRIMARY KEY(" + ", ".join(f'"{c}"' for c in pks) + ")")
    return f'CREATE TABLE "{table}" (' + ", ".join(lines) + ")"

def queries():
    out = []
    for p in sorted(DB.rglob("*.kt")):
        t = p.read_text()
        for m in re.finditer(r'@Query\(\s*((?:"""[\s\S]*?"""|"(?:[^"\\]|\\.)*"|\s|\+)+)\)', t):
            lits = re.findall(r'"""([\s\S]*?)"""|"((?:[^"\\]|\\.)*)"', m.group(1))
            sql = "".join(a or b for a, b in lits)
            line = t[:m.start()].count("\n") + 1
            out.append((p.relative_to(ROOT).as_posix(), line, " ".join(sql.split())))
    return out

def main():
    ents = entities()
    print(f"entities found: {len(ents)} -> {sorted(ents)}")
    con = sqlite3.connect(":memory:")
    for table, (cls, cols, args) in ents.items():
        con.execute(ddl(table, cols, args))
    bad = 0; n = 0
    for f, line, sql in queries():
        n += 1
        probe = re.sub(r":\w+", "?", sql)
        probe = re.sub(r"IN\s*\(\s*\?\s*\)", "IN (?)", probe, flags=re.I)
        try:
            con.execute("EXPLAIN " + probe, (None,) * probe.count("?"))   # EXPLAIN still wants a value per ?
        except sqlite3.Error as e:
            bad += 1; print(f"  FAIL {f}:{line}\n       {sql[:140]}\n       -> {e}")
    print(f"@Query statements checked against the entity schema: {n}; failing: {bad}")
    # ---- migrations: run the SQL in real SQLite, then compare what it builds with what the ENTITIES declare ----
    stmts = []
    for p in sorted(DB.rglob("*.kt")):
        text = p.read_text()
        for m in re.finditer(r'execSQL\(\s*((?:"""[\s\S]*?"""|"(?:[^"\\]|\\.)*"|\s|\+)+)(?:\.trim\w+\(\))?\s*,?\s*\)', text):
            lits = re.findall(r'"""([\s\S]*?)"""|"((?:[^"\\]|\\.)*)"', m.group(1))
            body = "".join(a or b for a, b in lits)
            if '"""' in m.group(1): body = "\n".join(l.strip() for l in body.strip().splitlines())   # trimIndent()
            stmts.append((p.name, " ".join(body.split())))
    mbad = 0
    scratch = sqlite3.connect(":memory:")
    expected_idx = {}
    for table, (cls, cols, args) in ents.items():
        for idx in re.findall(r'Index\(\s*value\s*=\s*\[([^\]]*)\]', args):
            names = [x.strip().strip('"') for x in idx.split(",")]
            expected_idx.setdefault(table, set()).add("index_" + table + "_" + "_".join(names))
    created_tables, created_idx = set(), {}
    for fname, sql in stmts:
        alt = re.match(r"ALTER TABLE\s+`?(\w+)`?\s+ADD COLUMN\s+`?(\w+)`?\s+(\w+)(\s+NOT NULL)?", sql, re.I)
        try:
            if alt:
                tbl, col, ty, nn = alt.group(1), alt.group(2), alt.group(3).upper(), bool(alt.group(4))
                scratch.execute(f"CREATE TABLE IF NOT EXISTS {tbl} (stub INTEGER)"); scratch.execute(sql)
                ent = {c: (t_, nu) for c, t_, nu, _ in ents.get(tbl, (None, [], None))[1]}
                if col not in ent: raise sqlite3.Error(f"entity {tbl} has no column {col}")
                if ent[col][0] != ty or ent[col][1] == nn: raise sqlite3.Error(f"column {tbl}.{col}: migration says {ty}{' NOT NULL' if nn else ''}, entity says {ent[col][0]}{'' if ent[col][1] else ' NOT NULL'}")
            else:
                scratch.execute(sql)
                ct = re.match(r"CREATE TABLE(?: IF NOT EXISTS)?\s+`?(\w+)`?", sql, re.I)
                ci = re.match(r"CREATE (?:UNIQUE )?INDEX(?: IF NOT EXISTS)?\s+`?(\w+)`?\s+ON\s+`?(\w+)`?", sql, re.I)
                if ct: created_tables.add(ct.group(1))
                if ci: created_idx.setdefault(ci.group(2), set()).add(ci.group(1))
        except sqlite3.Error as e:
            mbad += 1; print(f"  FAIL migration SQL in {fname}: {sql[:120]}\n       -> {e}")
    for tbl in sorted(created_tables):
        ref = sqlite3.connect(":memory:"); ref.execute(ddl(tbl, ents[tbl][1], ents[tbl][2])) if tbl in ents else None
        want = sorted(ref.execute(f"PRAGMA table_info({tbl})").fetchall()) if tbl in ents else None
        got = sorted(scratch.execute(f"PRAGMA table_info({tbl})").fetchall())
        norm = lambda rows: [(r[1], r[2].upper(), r[3], r[5]) for r in rows]      # name, type, notnull, pk position
        if want is None: mbad += 1; print(f"  FAIL migration creates table {tbl}, which no @Entity declares")
        elif norm(got) != norm(want):
            mbad += 1; print(f"  FAIL table {tbl}: migration builds {norm(got)} but the entity declares {norm(want)}")
        if created_idx.get(tbl, set()) != expected_idx.get(tbl, set()):
            mbad += 1; print(f"  FAIL indices of {tbl}: migration {sorted(created_idx.get(tbl, []))} vs entity {sorted(expected_idx.get(tbl, []))}")
    print(f"migration statements run in real SQLite: {len(stmts)}; tables they create and compare to their entity: {sorted(created_tables)}; failing: {mbad}")
    return 1 if (bad or mbad) else 0

def self_test():
    """Plant a wrong table in a @Query, and a nullability change in an entity, in a COPY of the tree; both must be caught."""
    import contextlib, io, shutil, tempfile
    global ROOT, DB
    saved = ROOT, DB
    tmp = pathlib.Path(tempfile.mkdtemp()) / "copy"
    shutil.copytree(saved[0], tmp, ignore=shutil.ignore_patterns(".git", "build", ".gradle"))

    def run_on(root):
        global ROOT, DB
        ROOT, DB = root, root / "core/database/src/main/java"
        with contextlib.redirect_stdout(io.StringIO()):
            return main()
    try:
        clean = run_on(tmp)
        dao = next(p for p in (tmp / "core/database/src/main/java").rglob("*Dao.kt") if re.search(r'@Query\("[^"]*FROM ', p.read_text()))
        original = dao.read_text()
        dao.write_text(re.sub(r'(@Query\("[^"]*FROM )', r"\1zz_", original, count=1))
        typo = run_on(tmp)
        dao.write_text(original)
        entity = tmp / "core/database/src/main/java/com/flowreel/core/database/entity/RemoteKeyEntity.kt"
        entity.write_text(entity.read_text().replace("val nextPageToken: String?,", "val nextPageToken: String,", 1))
        drift = run_on(tmp)
    finally:
        ROOT, DB = saved
        shutil.rmtree(tmp.parent, ignore_errors=True)
    checks = [("the untouched tree is clean", clean == 0), ("a @Query naming a table that does not exist is caught", typo != 0),
              ("an entity that disagrees with its migration (nullability) is caught", drift != 0)]
    ok = True
    for label, good in checks:
        print(f"{'ok  ' if good else 'FAIL'}  self-test: {label}")
        ok &= good
    return tc.result(tc.PASS if ok else tc.FAIL, "the script's own self-test")


if __name__ == "__main__":
    if "--self-test" in sys.argv:
        sys.exit(self_test())
    rc = main()
    sys.exit(tc.result(tc.PASS if rc == 0 else tc.FAIL, "every @Query and migration statement is valid in real SQLite against the entity schema" if rc == 0 else "see the FAIL lines above"))
