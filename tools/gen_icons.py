#!/usr/bin/env python3
"""Phosphor Icons (MIT) SVG -> Android vector. python3 tools/gen_icons.py <@phosphor-icons/core/assets papkasi>"""
import os, re, sys
SRC = sys.argv[1]
OUT = os.path.join(os.path.dirname(os.path.dirname(os.path.abspath(__file__))), "app/src/main/res/drawable")
BOLD = {
 "plus": "plus", "back": "arrow-left", "left": "caret-left", "right": "caret-right", "down": "caret-down",
 "search": "magnifying-glass", "edit": "pencil-simple", "backspace": "backspace", "check": "check", "close": "x",
 "calendar": "calendar-blank", "note": "note-pencil", "phone": "phone", "chat": "chat-text", "more": "dots-three-vertical",
 "out": "arrow-up-right", "in": "arrow-down-left", "transfer": "arrows-left-right", "debt": "hand-coins", "eye": "eye", "eye_off": "eye-slash",
 "download": "download-simple", "stop": "stop", "play": "play", "pause": "pause", "bell": "bell",
 "target": "target", "upload": "upload-simple", "copy": "copy",
}
FILL = {
 "nav_home": "wallet", "nav_spend": "receipt", "nav_debt": "users-three", "nav_more": "squares-four",
 "wallet": "wallet", "card": "credit-card", "bank": "bank", "savings": "piggy-bank", "coins": "coins",
 "clock": "clock", "tasks": "list-checks", "calc": "calculator", "save": "floppy-disk", "gear": "gear-six", "shield": "shield-check",
 "bolt": "lightning", "briefcase": "briefcase", "warning": "warning", "salary": "money-wavy", "star": "star", "user": "user",
 "c_food": "basket", "c_transport": "taxi", "c_housing": "house-line", "c_communication": "device-mobile", "c_clothes": "t-shirt",
 "c_health": "first-aid-kit", "c_education": "graduation-cap", "c_leisure": "coffee", "c_gifts": "gift", "c_taxes": "scales",
 "c_fees": "percent", "c_other": "dots-three-circle", "c_allowance": "bus", "c_refund": "arrow-bend-up-left", "c_tag": "tag",
}
def conv(name, svg_path):
    s = open(svg_path, encoding="utf-8").read()
    paths = re.findall(r'<path d="([^"]+)"', s)
    body = "\n".join(f'    <path android:fillColor="#FFFFFFFF" android:pathData="{p}" />' for p in paths)
    open(os.path.join(OUT, f"ic_{name}.xml"), "w", encoding="utf-8").write(
        '<?xml version="1.0" encoding="utf-8"?>\n<vector xmlns:android="http://schemas.android.com/apk/res/android"\n'
        '    android:width="24dp" android:height="24dp" android:viewportWidth="256" android:viewportHeight="256">\n' + body + "\n</vector>\n")
for style, d in (("bold", BOLD), ("fill", FILL)):
    for name, src in d.items():
        conv(name, os.path.join(SRC, style, f"{src}-{style}.svg"))
print("OK", len(BOLD) + len(FILL))
