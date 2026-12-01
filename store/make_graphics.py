"""Draws Couchmate's store graphics (and the app's TV banner) from the launcher icon's shapes.

python store/make_graphics.py  →  store/graphics/*.png and app/src/main/res/drawable-xhdpi/banner.png
"""
import os
from PIL import Image, ImageDraw, ImageFont

HERE = os.path.dirname(os.path.abspath(__file__))
OUT = os.path.join(HERE, 'graphics')
APP_BANNER = os.path.join(HERE, '..', 'app', 'src', 'main', 'res', 'drawable-xhdpi', 'banner.png')
os.makedirs(OUT, exist_ok=True)

NAVY = (18, 32, 70)
DEEP = (10, 14, 28)
BLUE = (61, 123, 255)
BLUE_DARK = (47, 99, 214)
BLUE_LIGHT = (91, 146, 255)
SOFT = (140, 178, 255)
WHITE = (255, 255, 255)
FONT_BOLD = 'C:/Windows/Fonts/segoeuib.ttf'
FONT = 'C:/Windows/Fonts/segoeui.ttf'
SS = 4  # drawn 4× larger, then scaled down: smooth edges


def couch(d, x, y, s):
    """The couch with the play button, as in ic_launcher.xml (108-unit viewport, shapes at 14..94), at (x, y), scale s."""
    def rr(x0, y0, x1, y1, r, fill):
        d.rounded_rectangle([x + x0 * s, y + y0 * s, x + x1 * s, y + y1 * s], radius=r * s, fill=fill)
    rr(18, 30, 82, 68, 12, BLUE)
    rr(14, 52, 38, 84, 8, BLUE_DARK)
    rr(70, 52, 94, 84, 8, BLUE_DARK)
    rr(36, 66, 72, 84, 6, BLUE_LIGHT)
    d.polygon([(x + 48 * s, y + 38 * s), (x + 48 * s, y + 56 * s), (x + 63 * s, y + 47 * s)], fill=WHITE)


def gradient(w, h, a, b):
    img = Image.new('RGB', (w, h), a)
    px = img.load()
    for j in range(h):
        for i in range(w):
            t = (i / w * 0.55 + j / h * 0.45)
            px[i, j] = tuple(int(a[k] + (b[k] - a[k]) * t) for k in range(3))
    return img


def wordmark(d, x, y, size):
    """'Couch' in white and 'mate' in blue, as in the app's menu."""
    f = ImageFont.truetype(FONT_BOLD, size)
    d.text((x, y), 'Couch', font=f, fill=WHITE)
    w = d.textlength('Couch', font=f)
    d.text((x + w, y), 'mate', font=f, fill=BLUE)
    return x + w + d.textlength('mate', font=f)


def finish(img, w, h, path):
    img.resize((w, h), Image.LANCZOS).save(path)
    print('wrote', os.path.relpath(path, HERE), f'{w}x{h}')


# App icon 512×512: the launcher icon on its navy square.
W = 512 * SS
img = Image.new('RGB', (W, W), NAVY)
couch(ImageDraw.Draw(img), 0, 0, W / 108)
finish(img, 512, 512, os.path.join(OUT, 'icon-512.png'))


def banner(w, h, with_tagline):
    W, H = w * SS, h * SS
    img = gradient(W // 8, H // 8, NAVY, DEEP).resize((W, H), Image.BILINEAR)
    d = ImageDraw.Draw(img)
    s = H / 108 * 0.62
    cx = W * 0.08
    cy = (H - 108 * s) / 2
    couch(d, cx - 14 * s, cy, s)
    size = int(H * (0.2 if with_tagline else 0.17))
    tx = cx + 94 * s
    ty = H / 2 - size * 0.72 - (size * 0.25 if with_tagline else 0)
    wordmark(d, tx, ty, size)
    if with_tagline:
        f = ImageFont.truetype(FONT, int(size * 0.36))
        d.text((tx + size * 0.04, ty + size * 1.28), 'IPTV for Android TV', font=f, fill=SOFT)
    return img


finish(banner(1280, 720, False), 1280, 720, os.path.join(OUT, 'tv-banner-1280x720.png'))
finish(banner(1024, 500, True), 1024, 500, os.path.join(OUT, 'feature-graphic-1024x500.png'))
finish(banner(640, 360, False), 640, 360, APP_BANNER)
