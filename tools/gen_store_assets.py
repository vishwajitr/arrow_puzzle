#!/usr/bin/env python3
"""Builds Play Store graphics from raw 1080x2400 emulator screenshots in store/raw (needs Pillow)."""
import os
from PIL import Image, ImageDraw, ImageFont

ROOT = os.path.join(os.path.dirname(__file__), "..", "store")
RAW, SHOTS = os.path.join(ROOT, "raw"), os.path.join(ROOT, "screenshots")
os.makedirs(SHOTS, exist_ok=True)
FONT = "/System/Library/Fonts/Helvetica.ttc"
ACCENT = "#2F5BEA"


def crop(name, out, top, height):
    # Play wants the long side <= 2x the short side: drop the status bar, and on game screens everything from the
    # banner ad down (store images must not show ads).
    im = Image.open(os.path.join(RAW, name + ".png")).convert("RGB")
    im.crop((0, top, im.width, top + height)).save(os.path.join(SHOTS, out + ".png"), optimize=True)


crop("1_home", "1-home", 100, 2000)
crop("2_diamond", "2-diamond", 100, 2000)
crop("3_pictures", "3-pictures", 100, 2000)
crop("4_level70", "4-level", 100, 2000)
crop("5_cleared", "5-cleared", 100, 2000)

# The 512x512 icon comes from tools/gen_icon.py (same geometry as the launcher icon).

# The 1024x500 feature graphic (store/feature-graphic.png) is designed separately; this script no longer touches it.
