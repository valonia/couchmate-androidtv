"""Draws the seasonal menu logos (the couch from the launcher icon, dressed up for a holiday).

python store/make_seasonal.py  →  docs/seasons/*.png  (served by GitHub Pages; the app picks one by date
from docs/seasons/seasons.json and falls back to its built-in logo_mark).

The couch sits where it does in logo_mark (80×56 units: 14..94 × 29..85 of the icon's 108-unit viewport), with
10 units of room on each side and 16 above and below for decorations: the canvas is 100×88 units (4..104 × 13..101),
and the app draws it centred on logo_mark's 36×25 dp box, at the same scale (45×39.6 dp). Transparent background.
"""
import math
import os
from PIL import Image, ImageDraw

HERE = os.path.dirname(os.path.abspath(__file__))
OUT = os.path.join(HERE, '..', 'docs', 'seasons')
os.makedirs(OUT, exist_ok=True)

U = 3          # output pixels per unit → 300×264
SS = 4         # drawn 4× larger, then scaled down
S = U * SS
W, H = 100, 88  # canvas in units
OX, OY = -4, -13  # icon units → canvas units

BLUE = (61, 123, 255)
BLUE_DARK = (47, 99, 214)
BLUE_LIGHT = (91, 146, 255)
WHITE = (255, 255, 255)


def canvas():
    img = Image.new('RGBA', (W * S, H * S), (0, 0, 0, 0))
    return img, ImageDraw.Draw(img)


def p(x, y):
    """Icon units → pixels."""
    return ((x + OX) * S, (y + OY) * S)


def rr(d, x0, y0, x1, y1, r, fill):
    d.rounded_rectangle([*p(x0, y0), *p(x1, y1)], radius=r * S, fill=fill)


def ellipse(d, cx, cy, rx, ry, fill):
    d.ellipse([*p(cx - rx, cy - ry), *p(cx + rx, cy + ry)], fill=fill)


def couch(d, back=BLUE, arms=BLUE_DARK, seat=BLUE_LIGHT, play=WHITE):
    rr(d, 18, 30, 82, 68, 12, back)
    rr(d, 14, 52, 38, 84, 8, arms)
    rr(d, 70, 52, 94, 84, 8, arms)
    rr(d, 36, 66, 72, 84, 6, seat)
    d.polygon([p(48, 38), p(48, 56), p(63, 47)], fill=play)


def save(img, name):
    path = os.path.join(OUT, name)
    img.resize((W * U, H * U), Image.LANCZOS).save(path)
    print('wrote', os.path.relpath(path, os.path.join(HERE, '..')))


def christmas():
    """Santa hat on the back's left corner, snow on the arms."""
    img, d = canvas()
    couch(d)
    snow = (236, 242, 255)
    # Snow caps on the armrests.
    rr(d, 14, 52, 38, 57, 2.5, snow)
    rr(d, 70, 52, 94, 57, 2.5, snow)
    # Hat: red cone leaning right, white brim and bobble.
    red = (220, 38, 52)
    d.polygon([p(18, 34), p(44, 34), p(41, 21), p(34, 13), p(25, 16)], fill=red)
    d.polygon([p(34, 13), p(41, 21), p(51, 25), p(47, 17)], fill=(190, 28, 42))
    rr(d, 14, 32, 46, 39, 3.5, WHITE)
    ellipse(d, 51, 25, 4, 4, WHITE)
    save(img, 'christmas.png')


def new_year():
    """Fireworks above the couch."""
    img, d = canvas()
    couch(d)
    def burst(cx, cy, r, colour):
        for i in range(10):
            a = i * math.pi / 5
            d.line([p(cx + math.cos(a) * r * 0.35, cy + math.sin(a) * r * 0.35),
                    p(cx + math.cos(a) * r, cy + math.sin(a) * r)], fill=colour, width=int(1.6 * S))
    burst(24, 31, 8, (255, 205, 60))
    burst(84, 29, 7, (255, 110, 170))
    save(img, 'new-year.png')


def valentine():
    """A heart instead of the play button, and a small one on the arm."""
    img, d = canvas()
    couch(d, play=BLUE)
    def heart(cx, cy, s, colour):
        ellipse(d, cx - s * 0.5, cy - s * 0.25, s * 0.55, s * 0.55, colour)
        ellipse(d, cx + s * 0.5, cy - s * 0.25, s * 0.55, s * 0.55, colour)
        d.polygon([p(cx - s * 1.02, cy - 0.05 * s), p(cx + s * 1.02, cy - 0.05 * s), p(cx, cy + s * 1.15)], fill=colour)
    heart(53, 46, 8, (255, 77, 109))
    heart(86, 47, 4, (255, 140, 165))
    save(img, 'valentine.png')


def easter():
    """Painted eggs on the seat and a yellow chick on the arm."""
    img, d = canvas()
    couch(d)
    def egg(cx, cy, colour, stripe):
        ellipse(d, cx, cy, 5, 6.5, colour)
        rr(d, cx - 5, cy - 1, cx + 5, cy + 1.5, 0.8, stripe)
    egg(44, 62, (255, 196, 61), (255, 120, 90))
    egg(56, 61, (120, 220, 150), (255, 255, 255))
    egg(67, 62, (255, 130, 190), (120, 200, 255))
    # Chick
    ellipse(d, 84, 47, 6, 5.5, (255, 214, 64))
    ellipse(d, 86, 40, 4, 4, (255, 214, 64))
    d.polygon([p(89.5, 39.5), p(93, 41), p(89.5, 42)], fill=(255, 140, 40))
    ellipse(d, 87, 39, 0.8, 0.8, (40, 40, 40))
    save(img, 'easter.png')


def midsummer():
    """A flower wreath on the back."""
    img, d = canvas()
    couch(d)
    green = (70, 170, 90)
    d.arc([*p(18, 22), *p(82, 42)], start=200, end=340, fill=green, width=int(2.2 * S))
    flowers = [(22, 33, (255, 255, 255)), (31, 27, (255, 220, 60)), (42, 23.5, (170, 120, 255)),
               (50, 22.5, (255, 255, 255)), (58, 23.5, (255, 120, 170)), (69, 27, (255, 220, 60)),
               (78, 33, (170, 120, 255))]
    for x, y, c in flowers:
        for i in range(5):
            a = i * 2 * math.pi / 5
            ellipse(d, x + math.cos(a) * 2, y + math.sin(a) * 2, 1.7, 1.7, c)
        ellipse(d, x, y, 1.3, 1.3, (255, 190, 40))
    save(img, 'midsummer.png')


def halloween():
    """An orange couch with a jack-o'-lantern face for the play button's place, and a bat."""
    img, d = canvas()
    couch(d, back=(255, 128, 32), arms=(214, 94, 18), seat=(255, 160, 70), play=(255, 128, 32))
    dark = (40, 22, 10)
    d.polygon([p(36, 44), p(42, 38), p(46, 44)], fill=dark)
    d.polygon([p(54, 44), p(58, 38), p(64, 44)], fill=dark)
    d.polygon([p(32, 52), p(68, 52), p(62, 60), p(56, 56), p(50, 60), p(44, 56), p(38, 60)], fill=dark)
    rr(d, 47, 25, 53, 31, 1.5, (70, 140, 50))  # stalk
    # Bat
    bat = (60, 40, 90)
    ellipse(d, 88, 40, 1.8, 2.4, bat)
    d.polygon([p(87, 40), p(82.5, 36), p(84, 40), p(82.5, 43)], fill=bat)
    d.polygon([p(89, 40), p(93.5, 36), p(92, 40), p(93.5, 43)], fill=bat)
    save(img, 'halloween.png')


christmas()
new_year()
valentine()
easter()
midsummer()
halloween()
