"""Redraws the letters in Pixelify Sans that read as each other at small sizes.

As drawn, 5 is an S, 2 is a Z, B is a G and T is an arrow, which is no good for scores and dates.
Everything here sits on the font's own 5x7 grid at its own weight. Run it on the original files
from https://github.com/eifetx/Pixelify-Sans (OFL, no reserved name):

    pip install fonttools skia-pathops
    python3 clear_font.py in.ttf out.ttf
"""
import sys

import pathops
from fontTools.pens.ttGlyphPen import TTGlyphPen
from fontTools.ttLib import TTFont

GLYPHS = {
    "B": "####. #...# #...# ####. #...# #...# ####.",
    "C": ".###. #...# #.... #.... #.... #...# .###.",
    "E": "##### #.... #.... ####. #.... #.... #####",
    "F": "##### #.... #.... ####. #.... #.... #....",
    "G": ".###. #...# #.... #.### #...# #...# .###.",
    "J": "..### ...#. ...#. ...#. ...#. #..#. .##..",
    "T": "##### ..#.. ..#.. ..#.. ..#.. ..#.. ..#..",
    "Z": "##### ....# ...#. ..#.. .#... #.... #####",
    "1": "..#.. .##.. ..#.. ..#.. ..#.. ..#.. .###.",
    "2": ".###. #...# ....# ...#. ..#.. .#... #####",
    "5": "##### #.... ####. ....# ....# #...# .###.",
    "7": "##### ....# ...#. ..#.. ..#.. ..#.. ..#..",
}
# (left, right, bottom, top) of the letter box, then the width and height of one stroke.
WEIGHTS = {"Regular": (60, 525, -12, 631, 93, 92), "Bold": (61, 542, -11, 638, 127, 136)}


def draw(rows, box):
    left, right, bottom, top, w, h = box
    path = pathops.Path()
    pen = path.getPen()
    for r, row in enumerate(rows.split()):
        for c, on in enumerate(row):
            if on != "#":
                continue
            x = round(left + c * (right - left - w) / 4)
            y = round(top - h - r * (top - bottom - h) / 6)
            pen.moveTo((x, y)); pen.lineTo((x, y + h)); pen.lineTo((x + w, y + h)); pen.lineTo((x + w, y)); pen.closePath()
    path.simplify(fix_winding=True, clockwise=True)
    out = TTGlyphPen(None)
    path.draw(out)
    return out.glyph()


def main(src, dst):
    font = TTFont(src)
    box = WEIGHTS[font["name"].getDebugName(2)]
    cmap, glyf, hmtx = font.getBestCmap(), font["glyf"], font["hmtx"]
    advance = hmtx[cmap[ord("B")]][0]
    for ch, rows in GLYPHS.items():
        name = cmap[ord(ch)]
        glyf[name] = draw(rows, box)
        glyf[name].recalcBounds(glyf)
        hmtx[name] = (advance, glyf[name].xMin)
    # The old outlines' hinting doesn't fit the new ones.
    for t in ("fpgm", "prep", "cvt "):
        if t in font:
            del font[t]
    for g in glyf.keys():
        if hasattr(glyf[g], "program"):
            glyf[g].removeHinting()
    font["name"].setName("Pixelify Sans, with B C E F G J T Z 1 2 5 7 redrawn for bitsports", 10, 3, 1, 0x409)
    font.save(dst)


if __name__ == "__main__":
    main(*sys.argv[1:])
