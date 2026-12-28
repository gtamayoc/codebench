"""Rebuild both original CodeBench Sans TrueType faces from glyphs.txt."""
from pathlib import Path
import subprocess
import unicodedata

from fontTools.fontBuilder import FontBuilder
from fontTools.pens.boundsPen import BoundsPen
from fontTools.pens.cu2quPen import Cu2QuPen
from fontTools.pens.transformPen import TransformPen
from fontTools.pens.ttGlyphPen import TTGlyphPen
from fontTools.svgLib.path import parse_path

HERE = Path(__file__).resolve().parent
OUTPUT = HERE.parents[1] / "assets" / "fonts"
FAMILY = "CodeBench Sans"


def centerlines():
    paths = {}
    for line in (HERE / "glyphs.txt").read_text(encoding="utf-8").splitlines():
        if line and not line.startswith("# Original") and not line.startswith("# Each"):
            char, path = line.split(maxsplit=1)
            paths[char] = path
    for char in "áéíóúüñÁÉÍÓÚÜÑ":
        base, accent = unicodedata.normalize("NFD", char)
        path = paths[base].split(" D")[0] if base == "i" else paths[base]
        x = {"i": 7, "I": 15, "U": 28, "N": 28}.get(base, 23)
        y = 82 if base.isupper() else 64
        if accent == "\u0301":
            mark = f"M{x-5} {y-3} L{x+6} {y+8}"
        elif accent == "\u0308":
            mark = f"D{x-9} {y+1} D{x+9} {y+1}"
        else:
            mark = f"M{x-14} {y} Q{x-9} {y+7} {x} {y+1} Q{x+8} {y-5} {x+14} {y+3}"
        paths[char] = path + " " + mark
    return paths


def build(style, width):
    paths = {".notdef": "M4 0 L4 66 L40 66 L40 0 Z M4 0 L40 66", **centerlines()}
    outlines = subprocess.run(
        ["java", "-Djava.awt.headless=true", str(HERE / "Outline.java"), str(width)],
        input="\n".join(paths.values()) + "\n", encoding="utf-8", capture_output=True, check=True
    ).stdout.splitlines()
    glyphs = {"space": TTGlyphPen(None).glyph()}
    metrics = {"space": (270, 0)}
    cmap = {32: "space", 160: "space"}
    for char, outline in zip(paths, outlines, strict=True):
        bounds = BoundsPen(None)
        parse_path(outline, bounds)
        left, _, right, _ = bounds.bounds
        ink_width = round(right - left)
        bearing = 47 if char in "mwMW" else 52
        advance = ink_width + 2 * bearing
        if char.isdecimal():
            advance = 583
            bearing = (advance - ink_width) // 2
        pen = TTGlyphPen(None)
        quadratic = Cu2QuPen(pen, max_err=1.0, reverse_direction=False)
        parse_path(outline, TransformPen(quadratic, (1, 0, 0, 1, bearing - left, 0)))
        name = ".notdef" if char == ".notdef" else f"uni{ord(char):04X}"
        glyphs[name] = pen.glyph()
        metrics[name] = (advance, bearing)
        if char != ".notdef":
            cmap[ord(char)] = name

    builder = FontBuilder(1000, isTTF=True)
    builder.setupGlyphOrder([".notdef", *[g for g in glyphs if g != ".notdef"]])
    builder.setupCharacterMap(cmap)
    builder.setupGlyf(glyphs)
    builder.setupHorizontalMetrics(metrics)
    builder.setupHorizontalHeader(ascent=955, descent=-245)
    builder.setupNameTable({
        "familyName": FAMILY, "styleName": style, "fullName": FAMILY + " " + style,
        "psName": "CodeBenchSans-" + style, "uniqueFontIdentifier": "CodeBenchSans-1.0-" + style,
        "version": "Version 1.000", "copyright": "Copyright 2026 The CodeBench Sans Project Authors",
        "licenseDescription": "SIL Open Font License, Version 1.1", "licenseInfoURL": "https://openfontlicense.org/"
    })
    bold = style == "Bold"
    builder.setupOS2(sTypoAscender=955, sTypoDescender=-245, usWinAscent=955,
                     usWinDescent=245, usWeightClass=700 if bold else 400,
                     fsSelection=32 if bold else 64, sxHeight=520, sCapHeight=700)
    builder.setupPost()
    builder.font["head"].macStyle = 1 if bold else 0
    builder.font["head"].created = builder.font["head"].modified = 3849984000
    builder.save(OUTPUT / f"CodeBenchSans-{style}.ttf")


if __name__ == "__main__":
    OUTPUT.mkdir(parents=True, exist_ok=True)
    build("Regular", 7.3)
    build("Bold", 10.6)
