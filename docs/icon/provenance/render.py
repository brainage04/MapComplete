#!/usr/bin/env python3
"""Draws the MapComplete icon from the textures in a Minecraft 26.3 client jar.

    python3 render.py <minecraft 26.3 client jar>
"""
import sys
import zipfile
from pathlib import Path

from pngio import Img, decode_png, scale, write_png

ROOT = Path(__file__).resolve().parents[3]
TEXTURES = "assets/minecraft/textures/"
SIZE = 16
TICK_ORIGIN = (1, 2)
OUTPUTS = {
    "docs/icon/icon.png": 1024,
    "docs/icon/icon-128.png": 128,
    "common/src/main/resources/assets/mapcomplete/icon.png": 128,
}


def texture(jar, name):
    return decode_png(jar.read(TEXTURES + name))[0]


def drawn_pixels(image):
    return {(x, y): image.get(x, y) for y in range(image.h) for x in range(image.w) if image.get(x, y)[3]}


def draw(jar):
    icon = Img(SIZE, SIZE)
    for (x, y), rgba in drawn_pixels(texture(jar, "item/filled_map.png")).items():
        icon.set(x, y, rgba)
    tick = drawn_pixels(texture(jar, "gui/sprites/container/beacon/confirm.png"))
    left, top = min(x for x, _ in tick), min(y for _, y in tick)
    for (x, y), rgba in tick.items():
        icon.set(x - left + TICK_ORIGIN[0], y - top + TICK_ORIGIN[1], rgba)
    return icon


def main():
    if len(sys.argv) != 2:
        sys.exit("usage: render.py <minecraft 26.3 client jar>")
    with zipfile.ZipFile(sys.argv[1]) as jar:
        icon = draw(jar)
    for path, size in OUTPUTS.items():
        write_png(ROOT / path, scale(icon, size // SIZE))


if __name__ == "__main__":
    main()
