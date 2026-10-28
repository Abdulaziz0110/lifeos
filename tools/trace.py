#!/usr/bin/env python3
"""Traceability: kod va testlardagi REQ-* / F.. / N.. belgilarini skanerlab docs/TRACEABILITY.md yaratadi (25.5)."""
import os, re
ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
REGISTRY = {
    "FIN": 6, "SAL": 7, "DEBT": 7, "TIME": 8, "CAL": 6, "WGT": 6, "AUTO": 5, "FRM": 6,
    "SEC": 5, "BAK": 6, "UX": 10, "I18N": 4, "CI": 5, "PERF": 8, "DATA": 6,
}
ids = [f"REQ-{m}-{i:02d}" for m, n in REGISTRY.items() for i in range(1, n + 1)]
ids += [f"F{i:02d}" for i in range(1, 31)] + [f"N{i:02d}" for i in range(1, 27)]

code, tests = {}, {}
req = re.compile(r"REQ-([A-Z0-9]+)-(\d\d)(?:\.\.(\d\d))?")
test_req = re.compile(r"\breq_([a-z0-9]+)_(\d\d)")
fn_see = re.compile(r"@see\s+([FN]\d\d)\b|\b([fn]\d\d)_[a-z]")
for base in ["core/engine/src", "app/src"]:
    for d, _, files in os.walk(os.path.join(ROOT, base)):
        for f in files:
            if not f.endswith(".kt"):
                continue
            path = os.path.relpath(os.path.join(d, f), ROOT)
            target = tests if "/test/" in path else code
            txt = open(os.path.join(d, f), encoding="utf-8").read()
            found = set()
            for m in req.finditer(txt):
                a = int(m.group(2)); b = int(m.group(3) or a)
                found |= {f"REQ-{m.group(1)}-{i:02d}" for i in range(a, b + 1)}
            for m in test_req.finditer(txt):
                found.add(f"REQ-{m.group(1).upper()}-{m.group(2)}")
            for m in fn_see.finditer(txt):
                found.add((m.group(1) or m.group(2)).upper())
            for i in found:
                target.setdefault(i, set()).add(os.path.basename(path))

rows = ["# TRACEABILITY (avtomatik: `python3 tools/trace.py`)", "",
        "Holat: **COVERED** — kodda va testda; **CODE-ONLY** — testsiz; **UNCOVERED** — topilmadi (amalga oshirilmagan yoki belgilanmagan).", "",
        "| ID | Kod | Test | Holat |", "|---|---|---|---|"]
stats = {"COVERED": 0, "CODE-ONLY": 0, "TEST-ONLY": 0, "UNCOVERED": 0}
for i in ids:
    c = ", ".join(sorted(code.get(i, []))); t = ", ".join(sorted(tests.get(i, [])))
    st = "COVERED" if c and t else "CODE-ONLY" if c else "TEST-ONLY" if t else "UNCOVERED"
    stats[st] += 1
    rows.append(f"| {i} | {c or '—'} | {t or '—'} | {st} |")
rows += ["", "**Jami:** " + ", ".join(f"{k}: {v}" for k, v in stats.items())]
open(os.path.join(ROOT, "docs", "TRACEABILITY.md"), "w", encoding="utf-8").write("\n".join(rows) + "\n")
print(stats)
