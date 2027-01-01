#!/usr/bin/env python3
"""Shriftlarni kerakli harf va qalinliklarga qisqartiradi (OFL). python3 tools/gen_fonts.py <Commissioner.ttf, Bitter.ttf papkasi>"""
import os, sys
from fontTools.ttLib import TTFont
from fontTools.varLib import instancer
from fontTools import subset
SRC = sys.argv[1]
OUT = os.path.join(os.path.dirname(os.path.dirname(os.path.abspath(__file__))), "app/src/main/res/font")
os.makedirs(OUT, exist_ok=True)
U = list(range(0x20, 0x180)) + list(range(0x400, 0x500)) + [0x2BB, 0x2BC, 0x2019, 0x2018, 0x201C, 0x201D, 0x2013, 0x2014, 0x2022, 0x2026, 0x2212, 0x2192, 0x20AC, 0xA0, 0x202F, 0xD7, 0xF7]
NEED = "ўқғҳЎҚҒҲёъ−•→—'’×÷"
def make(src, out, **axes):
    f = instancer.instantiateVariableFont(TTFont(os.path.join(SRC, src)), axes)
    o = subset.Options(); o.layout_features = ["kern", "mark", "mkmk", "ccmp", "locl", "tnum", "liga"]; o.name_IDs = [0, 1, 2, 13, 14]; o.hinting = False
    s = subset.Subsetter(o); s.populate(unicodes=U); s.subset(f)
    miss = [c for c in NEED if ord(c) not in f.getBestCmap()]
    assert not miss, (out, miss)
    f.save(os.path.join(OUT, out)); print(out, os.path.getsize(os.path.join(OUT, out)) // 1024, "KB")
for w, n in ((400, "regular"), (600, "semibold"), (700, "bold")):
    make("Commissioner.ttf", f"text_{n}.ttf", wght=w, slnt=0, FLAR=0, VOLM=0)
for w, n in ((600, "semibold"), (800, "bold")):
    make("Bitter.ttf", f"num_{n}.ttf", wght=w)
