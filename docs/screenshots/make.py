"""Compose the README banner from the screenshots in this folder.

Run: python3 docs/screenshots/make.py  (needs Pillow). Writes banner.png beside this file.
Diary sits in the middle at full height, its neighbours step down, so the row reads like a fan.
The background is transparent and each shot has a thin grey edge, so it reads on GitHub's light and dark themes.
"""
from pathlib import Path
from PIL import Image, ImageDraw

HERE = Path(__file__).resolve().parent
ORDER = ["diary-actions", "watchlist", "diary", "rewind", "watchlist-actions"]
SCALE = [0.80, 0.90, 1.00, 0.90, 0.80]
H = 900            # height of the middle shot, px
GAP = 36           # gap between shots, px
STATUS_BAR = 150   # crop the phone's status bar (time, battery) off the top, px of the original
EDGE = (128, 128, 128, 110)


def shot(name, h):
    im = Image.open(HERE / f"{name}.jpg").convert("RGB")
    im = im.crop((0, STATUS_BAR, im.width, im.height))
    w = round(im.width * h / im.height)
    im = im.resize((w, h), Image.LANCZOS).convert("RGBA")
    r = round(w * 0.075)
    mask = Image.new("L", (w, h), 0)
    ImageDraw.Draw(mask).rounded_rectangle((0, 0, w - 1, h - 1), r, fill=255)
    im.putalpha(mask)
    ImageDraw.Draw(im).rounded_rectangle((0, 0, w - 1, h - 1), r, outline=EDGE, width=2)
    return im


shots = [shot(n, round(H * s)) for n, s in zip(ORDER, SCALE)]
W = sum(s.width for s in shots) + GAP * (len(shots) - 1)
out = Image.new("RGBA", (W, H), (0, 0, 0, 0))
x = 0
for s in shots:
    out.alpha_composite(s, (x, (H - s.height) // 2))
    x += s.width + GAP
out.save(HERE / "banner.png", optimize=True)
print(f"banner.png {W}x{H}")
