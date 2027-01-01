#!/usr/bin/env python3
"""strings_source.py → res/values{,-ru,-en}/strings.xml; foydalanilmagan/yo'q kalitlarni tekshiradi."""
import os, re, sys
ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
sys.path.insert(0, os.path.join(ROOT, "tools"))
from strings_source import S

def esc(t):
    t = t.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;")
    t = t.replace("\\", "\\\\").replace("'", "\\'").replace('"', '\\"').replace("\n", "\\n")
    if t.startswith("@") or t.startswith("?"):
        t = "\\" + t
    return t

def used_keys():
    keys = set()
    main = os.path.join(ROOT, "app", "src", "main")
    for d, _, files in os.walk(main):
        for f in files:
            if f.endswith((".kt", ".xml")) and "strings.xml" not in f:
                txt = open(os.path.join(d, f), encoding="utf-8").read()
                keys |= set(re.findall(r"R\.string\.([A-Za-z0-9_]+)", txt))
                keys |= set(re.findall(r"@string/([A-Za-z0-9_]+)", txt))
    return keys

def main():
    used = used_keys()
    missing = sorted(used - set(S))
    unused = sorted(set(S) - used)
    if missing:
        print("YO'Q KALITLAR:", missing); sys.exit(1)
    # values-uz alohida kerak: telefon tillari [uz, ru] bo'lsa, Android belgisiz papkani uz deb bilmay, ruschasini tanlab qo'yadi
    for i, folder in ((0, "values"), (0, "values-uz"), (1, "values-ru"), (2, "values-en")):
        out = ['<?xml version="1.0" encoding="utf-8"?>', "<!-- tools/gen_strings.py tomonidan yaratilgan. Qo'lda tahrirlamang: tools/strings_source.py -->", "<resources>"]
        for k, v in S.items():
            text = v[i]
            # argumentlar soni tillar orasida bir xil bo'lishi kerak
            args = [set(re.findall(r"%(\d)\$([sd])", x)) for x in v]
            if not (args[0] == args[1] == args[2]):
                print("ARGUMENT MOS EMAS:", k); sys.exit(1)
            attrs = ""
            if k == "app_name" and folder != "values":
                continue
            if k == "app_name":
                attrs = ' translatable="false"'
            if "%" in text and not re.search(r"%\d\$[sd]", text):
                attrs = ' formatted="false"'
            out.append(f'    <string name="{k}"{attrs}>{esc(text)}</string>')
        out.append("</resources>\n")
        path = os.path.join(ROOT, "app", "src", "main", "res", folder, "strings.xml")
        os.makedirs(os.path.dirname(path), exist_ok=True)
        open(path, "w", encoding="utf-8").write("\n".join(out))
    print(f"OK: {len(S)} kalit, ishlatilgan {len(used)}, ishlatilmagan: {unused}")

main()
