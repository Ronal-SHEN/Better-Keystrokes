#!/usr/bin/env python3
"""Generates the pixel-font glyph sheets used by Better Keystrokes.

All icons are drawn like font glyphs: at most 7 pixels tall (the height of a Minecraft capital
letter) and at most 9 wide, so they sit on a text line next to normal letters. They are emitted
as Minecraft "bitmap" font providers (PNG sheet + font JSON), so the game renders them exactly
like text (including the text shadow).

There are two resolutions in the same font:
  * icons.png    - 9x9 cells drawn 1:1 (one texel = one GUI pixel), at most 7px tall.
  * icons_hd.png - 16x16 cells drawn at half size (two texels = one GUI pixel), at most 14
                   texels tall, for icons that need more detail (the mouse, with 1-texel lines).
plus two small fonts: tiny.png (3x5 timing digits) and count.png ("x3" counts at half size).

Sources / credits
  * skull: "Icons N Buttons" by IvoryRed (CC0 1.0) - https://ivoryred.itch.io/icons-n-buttons
  * everything else drawn for this mod (Apache-2.0, same as the code). Kenney's CC0 "1-Bit Input
    Prompts" mouse was tried, but its 2-texel outline is too heavy at this size.

Usage:  python3 tools/gen_glyphs.py [--preview out.png]
"""
import json
import os
import sys

from PIL import Image

ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
ASSETS = os.path.join(ROOT, "src", "common", "resources", "assets", "betterkeystrokes")

# Palette. Glyph pixels are multiplied by the text colour at runtime, so '#' / 'w' (white) take
# the colour of the key cap text; the greys keep their relative brightness.
PALETTE = {
    "#": (255, 255, 255, 255),
    "w": (255, 255, 255, 255),   # highlighted part (pressed mouse button)
    "g": (150, 150, 150, 255),   # mouse outline
    "d": (60, 60, 60, 255),      # mouse seams
    "k": (235, 235, 235, 255),   # steel
    "b": (165, 165, 175, 255),   # steel shade
    "n": (139, 90, 43, 255),     # wooden handle
    "B": (194, 195, 199, 255),   # IvoryRed skull shade
    "K": (255, 241, 232, 255),   # IvoryRed skull white
}

CELL = 9         # glyph cell (9x9); icons are vertically centred in it
MAX_H = 7        # = capital letter height

# ---------------------------------------------------------------------------------------------
# Icon glyphs. Rows are left aligned (Minecraft measures the advance from the right-most opaque
# column). The 9px cell starts one pixel above the text line (ascent 8), so a 7px icon centred in
# it covers exactly the rows of a capital letter.
# ---------------------------------------------------------------------------------------------
ICONS = {}


def icon(name, art, codepoint):
    rows = [r.rstrip() for r in art.strip("\n").split("\n")]
    assert len(rows) <= MAX_H, (name, len(rows))
    assert max(len(r) for r in rows) <= CELL, (name, max(len(r) for r in rows))
    ICONS[name] = (codepoint, rows)


# ---- mouse: high resolution, see HD_ICONS below ----

# ---- key symbols (physical key caps) ----
icon("arrow_up", """
..#..
.###.
#.#.#
..#..
..#..
..#..
..#..
""", 0xE010)
icon("arrow_down", """
..#..
..#..
..#..
..#..
#.#.#
.###.
..#..
""", 0xE011)
icon("arrow_left", """
..#....
.#.....
#######
.#.....
..#....
""", 0xE012)
icon("arrow_right", """
....#..
.....#.
#######
.....#.
....#..
""", 0xE013)
icon("shift", """
...#...
..#.#..
.#...#.
##...##
.#...#.
.#...#.
.#####.
""", 0xE014)
icon("enter", """
......#
......#
..#...#
.#....#
#######
.#.....
..#....
""", 0xE015)
icon("backspace", """
...#####
..#.....#
.#..#.#.#
#....#..#
.#..#.#.#
..#.....#
...######
""", 0xE016)
icon("tab", """
#....#.
#.....#
#######
#.....#
#....#.
""", 0xE017)
icon("space", """
#.......#
#.......#
#########
""", 0xE018)
icon("command", """
##...##
#.#.#.#
.#####.
..#.#..
.#####.
#.#.#.#
##...##
""", 0xE019)
icon("ctrl", """
...#...
..#.#..
.#...#.
#.....#
""", 0xE01A)
icon("alt", """
###..##
...#...
....#..
.....##
""", 0xE01B)
icon("caps", """
...#...
..#.#..
.#...#.
##...##
.#####.
.......
.#####.
""", 0xE01C)
icon("super", """
###.###
###.###
###.###
.......
###.###
###.###
###.###
""", 0xE01D)

# ---- mouse for the plain-text HUD: solid, letter sized, two separated buttons ("🖱5") ----
icon("mouse_solid", """
.#.#.
##.##
##.##
.....
#####
#####
.###.
""", 0xE008)

# ---- environment glyphs (multi-colour, drawn without a key cap) ----
icon("hit", """
.....kw
....kw.
...kw..
.bkw...
..b....
.n.b...
n......
""", 0xE050)
# skull: IvoryRed "Icons N Buttons" (CC0)
icon("death", """
..BKKB..
.BKKKKB.
B..BB..B
B..BB..B
BKKKKKKB
.KKBBKK.
..B..B..
""", 0xE052)

# ---------------------------------------------------------------------------------------------
# High resolution icons (16x16 cells, drawn at half size): Kenney's 1-bit mouse, shortened to 14
# rows so it is exactly as tall as a capital letter.
# ---------------------------------------------------------------------------------------------
HD_CELL = 16
HD_ICONS = {}


def hd_icon(name, rows, codepoint):
    assert len(rows) <= 14 and max(len(r) for r in rows) <= HD_CELL, name
    HD_ICONS[name] = (codepoint, rows)


# 11x14, 1-texel lines: rounded body, button divider, wheel, seam between buttons and body
MOUSE_BASE = ["...ggggg...",
              ".gg..g..gg.",
              ".g..ggg..g.",
              "g...g.g...g",
              "g...g.g...g",
              "g...ggg...g",
              "ggggggggggg",
              "g.........g",
              "g.........g",
              "g.........g",
              "g.........g",
              ".g.......g.",
              ".gg.....gg.",
              "...ggggg..."]


def mouse(lit=()):
    """Grey outline ('g'); the used part lit white ('w')."""
    rows = [list(r) for r in MOUSE_BASE]
    for x, y in lit:
        rows[y][x] = "w"
    return ["".join(r) for r in rows]


LEFT_BUTTON = [(3, 1), (4, 1), (2, 2), (3, 2)] + [(x, y) for x in (1, 2, 3) for y in (3, 4, 5)]
RIGHT_BUTTON = [(10 - x, y) for x, y in LEFT_BUTTON]
WHEEL_TOP = [(4, 2), (5, 2), (6, 2), (4, 3), (5, 3), (6, 3)]
WHEEL_BOTTOM = [(4, 4), (5, 4), (6, 4), (4, 5), (5, 5), (6, 5)]
hd_icon("mouse", mouse(), 0xE003)
hd_icon("mouse_left", mouse(LEFT_BUTTON), 0xE000)
hd_icon("mouse_right", mouse(RIGHT_BUTTON), 0xE001)
hd_icon("mouse_middle", mouse(WHEEL_TOP + WHEEL_BOTTOM), 0xE002)
hd_icon("wheel_up", mouse(WHEEL_TOP), 0xE006)
hd_icon("wheel_down", mouse(WHEEL_BOTTOM), 0xE007)
# side buttons: a lit section of the left edge
hd_icon("mouse_forward", mouse([(x, y) for x in (0, 1) for y in (7, 8)]), 0xE005)   # button 5 (upper)
hd_icon("mouse_back", mouse([(x, y) for x in (0, 1) for y in (9, 10)]), 0xE004)     # button 4 (lower)

# 3x5 digits shared by the tiny fonts
DIGITS = {
    "0": ["###", "#.#", "#.#", "#.#", "###"],
    "1": [".#.", "##.", ".#.", ".#.", "###"],
    "2": ["###", "..#", "###", "#..", "###"],
    "3": ["###", "..#", ".##", "..#", "###"],
    "4": ["#.#", "#.#", "###", "..#", "..#"],
    "5": ["###", "#..", "###", "..#", "###"],
    "6": ["###", "#..", "###", "#.#", "###"],
    "7": ["###", "..#", "..#", ".#.", ".#."],
    "8": ["###", "#.#", "###", "#.#", "###"],
    "9": ["###", "#.#", "###", "..#", "###"],
}
# ---------------------------------------------------------------------------------------------
# Tiny 3x5 font for the "+85ms" timing labels (codepoints are the real ASCII characters, the
# font is selected through the component style).
# ---------------------------------------------------------------------------------------------
TINY_CELL_W, TINY_CELL_H = 5, 6
TINY = dict((k, v) for k, v in DIGITS.items())
TINY.update({
    "m": [".....", "####.", "#.#.#", "#.#.#", "#.#.#"],
    "s": ["...", ".##", "#..", "..#", "##."],
    ".": [".", ".", ".", ".", "#"],
    "+": ["...", ".#.", "###", ".#.", "..."],
    "-": ["...", "...", "###", "...", "..."],
    "x": ["...", "#.#", ".#.", "#.#", "..."],
    "t": [".#.", "###", ".#.", ".#.", ".##"],
    "k": ["#..", "#.#", "##.", "#.#", "#.#"],
    ">": ["#..", ".#.", "..#", ".#.", "#.."],
    "<": ["..#", ".#.", "#..", ".#.", "..#"],
    "?": ["##.", "..#", ".#.", "...", ".#."],
})
TINY_ORDER = "0123456789ms.+-xtk><?"

# "x3" next to an icon: the same 3x5 digits drawn at half size (4x8 cells, rows 1-5 used so the
# digits sit on the text baseline).
COUNT_CELL_W, COUNT_CELL_H = 4, 8
COUNT_ORDER = "x0123456789"


def draw_rows(img, ox, oy, rows, color=None):
    for y, row in enumerate(rows):
        for x, ch in enumerate(row):
            if ch != ".":
                img.putpixel((ox + x, oy + y), color if color and ch == "#" else PALETTE[ch])


def build_icons():
    names = sorted(ICONS, key=lambda n: ICONS[n][0])
    cols = 16
    rows_n = (len(names) + cols - 1) // cols
    img = Image.new("RGBA", (cols * CELL, rows_n * CELL), (0, 0, 0, 0))
    chars = [[None] * cols for _ in range(rows_n)]
    for idx, name in enumerate(names):
        cp, rows = ICONS[name]
        cx, cy = (idx % cols) * CELL, (idx // cols) * CELL
        draw_rows(img, cx, cy + (CELL - len(rows)) // 2, rows)
        chars[idx // cols][idx % cols] = chr(cp)
    # Unused cells must still map to a char: use distinct private-use code points.
    filler = 0xE0F0
    for r in range(rows_n):
        for c in range(cols):
            if chars[r][c] is None:
                chars[r][c] = chr(filler)
                filler += 1
    return img, ["".join(r) for r in chars], names


def build_hd_icons():
    names = sorted(HD_ICONS, key=lambda n: HD_ICONS[n][0])
    cols = 8
    rows_n = (len(names) + cols - 1) // cols
    img = Image.new("RGBA", (cols * HD_CELL, rows_n * HD_CELL), (0, 0, 0, 0))
    chars = [[None] * cols for _ in range(rows_n)]
    for idx, name in enumerate(names):
        cp, rows = HD_ICONS[name]
        draw_rows(img, (idx % cols) * HD_CELL, (idx // cols) * HD_CELL, rows)  # top aligned: ascent 7
        chars[idx // cols][idx % cols] = chr(cp)
    filler = 0xE0E0
    for r in range(rows_n):
        for c in range(cols):
            if chars[r][c] is None:
                chars[r][c] = chr(filler)
                filler += 1
    return img, ["".join(r) for r in chars], names


def build_tiny():
    img = Image.new("RGBA", (len(TINY_ORDER) * TINY_CELL_W, TINY_CELL_H), (0, 0, 0, 0))
    for i, ch in enumerate(TINY_ORDER):
        draw_rows(img, i * TINY_CELL_W, 0, TINY[ch])
    return img, [TINY_ORDER]


def build_count():
    img = Image.new("RGBA", (len(COUNT_ORDER) * COUNT_CELL_W, COUNT_CELL_H), (0, 0, 0, 0))
    for i, ch in enumerate(COUNT_ORDER):
        rows = TINY[ch]
        draw_rows(img, i * COUNT_CELL_W, 1 + (5 - len(rows)), rows)
    return img, [COUNT_ORDER]


def build_mod_icon():
    """32x32 pixel art (two key caps joined by "+85ms"), scaled 4x to 128x128."""
    img = Image.new("RGBA", (32, 32), (0, 0, 0, 0))
    bg, border, fill, lip = (38, 44, 58, 255), (216, 216, 216, 255), (26, 26, 26, 255), (110, 110, 110, 255)
    for y in range(32):
        for x in range(32):
            corner = (x in (0, 31) and y in (0, 1, 30, 31)) or (y in (0, 31) and x in (0, 1, 30, 31))
            if not corner:
                img.putpixel((x, y), bg)

    def cap(x0, y0, w, h, glyph_rows, color):
        for x in range(x0 + 1, x0 + w - 1):
            img.putpixel((x, y0), border)
            img.putpixel((x, y0 + h - 1), border)
            img.putpixel((x, y0 + h), lip)
        for y in range(y0 + 1, y0 + h - 1):
            img.putpixel((x0, y), border)
            img.putpixel((x0 + w - 1, y), border)
            for x in range(x0 + 1, x0 + w - 1):
                img.putpixel((x, y), fill)
        gw = max(len(r) for r in glyph_rows)
        draw_rows(img, x0 + (w - gw) // 2, y0 + (h - len(glyph_rows)) // 2, glyph_rows, color)

    cap(3, 7, 11, 11, ICONS["shift"][1], None)
    cap(18, 7, 12, 11, ICONS["arrow_up"][1], None)
    label = "+85ms"
    x = 16 - (sum(len(TINY[c][0]) + 1 for c in label) - 1) // 2
    for c in label:
        draw_rows(img, x, 22, TINY[c], (217, 217, 217, 255))
        x += len(TINY[c][0]) + 1
    return img.resize((128, 128), Image.NEAREST)


def main():
    icons_img, icon_chars, names = build_icons()
    hd_img, hd_chars, hd_names = build_hd_icons()
    tiny_img, tiny_chars = build_tiny()
    count_img, count_chars = build_count()

    tex_dir = os.path.join(ASSETS, "textures", "font")
    font_dir = os.path.join(ASSETS, "font")
    os.makedirs(tex_dir, exist_ok=True)
    os.makedirs(font_dir, exist_ok=True)
    icons_img.save(os.path.join(tex_dir, "icons.png"))
    hd_img.save(os.path.join(tex_dir, "icons_hd.png"))
    tiny_img.save(os.path.join(tex_dir, "tiny.png"))
    count_img.save(os.path.join(tex_dir, "count.png"))
    build_mod_icon().save(os.path.join(ASSETS, "icon.png"))

    # ascent 8: the 9px cell starts one pixel above normal letters, so a 7px icon centred in
    # it lines up with a capital letter.
    with open(os.path.join(font_dir, "icons.json"), "w", encoding="utf-8") as f:
        json.dump({"providers": [
            {"type": "bitmap", "file": "betterkeystrokes:font/icons_hd.png",
             "height": 8, "ascent": 7, "chars": hd_chars},
            {"type": "bitmap", "file": "betterkeystrokes:font/icons.png",
             "height": CELL, "ascent": 8, "chars": icon_chars}]}, f, indent=2, ensure_ascii=False)
        f.write("\n")
    with open(os.path.join(font_dir, "tiny.json"), "w", encoding="utf-8") as f:
        json.dump({"providers": [
            {"type": "space", "advances": {" ": 2}},
            {"type": "bitmap", "file": "betterkeystrokes:font/tiny.png",
             "height": TINY_CELL_H, "ascent": 5, "chars": tiny_chars}]}, f, indent=2, ensure_ascii=False)
        f.write("\n")

    # height 4 = half size; ascent 3 puts the 8-texel cell 4px below the line top -> digits end on the baseline
    with open(os.path.join(font_dir, "count.json"), "w", encoding="utf-8") as f:
        json.dump({"providers": [
            {"type": "bitmap", "file": "betterkeystrokes:font/count.png",
             "height": COUNT_CELL_H // 2, "ascent": 3, "chars": count_chars}]}, f, indent=2, ensure_ascii=False)
        f.write("\n")

    if len(sys.argv) > 2 and sys.argv[1] == "--preview":
        scale = 8
        big = icons_img.resize((icons_img.width * scale, icons_img.height * scale), Image.NEAREST)
        out = Image.new("RGBA", big.size, (40, 40, 52, 255))
        out.alpha_composite(big)
        out.save(sys.argv[2])
    if len(sys.argv) > 2 and sys.argv[1] == "--preview":
        big = hd_img.resize((hd_img.width * 6, hd_img.height * 6), Image.NEAREST)
        out = Image.new("RGBA", big.size, (40, 40, 52, 255))
        out.alpha_composite(big)
        out.save(sys.argv[2].replace(".png", "_hd.png"))
    print("icons:", len(names), "+", len(hd_names), "hd glyphs ->", os.path.relpath(tex_dir, ROOT))


if __name__ == "__main__":
    main()
