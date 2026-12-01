"""Made-up channels, films and series with drawn art, for store screenshots (no real titles, posters or logos).

python store/demo/make_demo.py  →  store/demo/catalog.json and store/demo/img/*.png
"""
import json, os, random
from PIL import Image, ImageDraw, ImageFont, ImageFilter

HERE = os.path.dirname(os.path.abspath(__file__))
IMG = os.path.join(HERE, 'img')
os.makedirs(IMG, exist_ok=True)
BOLD = 'C:/Windows/Fonts/segoeuib.ttf'
REG = 'C:/Windows/Fonts/segoeui.ttf'
random.seed(7)

PALETTES = [
    [(255, 94, 98), (255, 153, 102)], [(58, 123, 213), (0, 210, 255)], [(17, 153, 142), (56, 239, 125)],
    [(142, 45, 226), (74, 0, 224)], [(252, 74, 26), (247, 183, 51)], [(15, 32, 39), (44, 83, 100)],
    [(238, 9, 121), (255, 106, 0)], [(0, 180, 219), (0, 131, 176)], [(86, 171, 47), (168, 224, 99)],
    [(97, 67, 133), (81, 99, 149)], [(255, 65, 108), (255, 75, 43)], [(35, 37, 38), (65, 67, 69)],
]


def grad(w, h, a, b, angle=0.6):
    img = Image.new('RGB', (w // 4, h // 4))
    px = img.load()
    for j in range(h // 4):
        for i in range(w // 4):
            t = (i / (w / 4) * (1 - angle) + j / (h / 4) * angle)
            px[i, j] = tuple(int(a[k] + (b[k] - a[k]) * t) for k in range(3))
    return img.resize((w, h), Image.BILINEAR)


def art(w, h, pal, seed):
    """Soft abstract shapes over a gradient."""
    r = random.Random(seed)
    img = grad(w, h, *pal, angle=r.random())
    layer = Image.new('RGBA', (w, h), (0, 0, 0, 0))
    d = ImageDraw.Draw(layer)
    for _ in range(7):
        cx, cy, rad = r.randint(0, w), r.randint(0, h), r.randint(min(w, h) // 6, min(w, h) // 2)
        c = r.choice([(255, 255, 255), pal[0], pal[1], (0, 0, 0)])
        d.ellipse([cx - rad, cy - rad, cx + rad, cy + rad], fill=c + (r.randint(30, 90),))
    layer = layer.filter(ImageFilter.GaussianBlur(min(w, h) // 25))
    return Image.alpha_composite(img.convert('RGBA'), layer).convert('RGB')


def fit_text(d, text, font, max_w):
    words, lines, cur = text.split(), [], ''
    for w in words:
        t = (cur + ' ' + w).strip()
        if d.textlength(t, font=font) <= max_w: cur = t
        else: lines.append(cur); cur = w
    lines.append(cur)
    return lines


def poster(name, title, pal, seed):
    img = art(400, 600, pal, seed)
    d = ImageDraw.Draw(img)
    f = ImageFont.truetype(BOLD, 46)
    lines = fit_text(d, title.upper(), f, 340)
    y = 600 - 60 - len(lines) * 52
    for ln in lines:
        d.text((200 - d.textlength(ln, font=f) / 2, y), ln, font=f, fill=(255, 255, 255))
        y += 52
    img.save(os.path.join(IMG, name))


def wide(name, pal, seed, w=1280, h=720):
    art(w, h, pal, seed).save(os.path.join(IMG, name))


def logo(name, text, pal):
    img = Image.new('RGBA', (256, 160), (0, 0, 0, 0))
    d = ImageDraw.Draw(img)
    d.rounded_rectangle([8, 8, 248, 152], radius=28, fill=pal[0])
    f = ImageFont.truetype(BOLD, 60 if len(text) <= 3 else 46)
    d.text((128 - d.textlength(text, font=f) / 2, 80 - 36), text, font=f, fill=(255, 255, 255))
    img.save(os.path.join(IMG, name))


live_cats = [('1', 'News'), ('2', 'Sports'), ('3', 'Entertainment'), ('4', 'Kids'), ('5', 'Documentary')]
channels = [
    ('Northwind News', 'NW', '1'), ('Daily Report', 'DR', '1'), ('Metro 24', 'M24', '1'), ('World Today', 'WT', '1'),
    ('Arena One', 'A1', '2'), ('Arena Two', 'A2', '2'), ('Goal TV', 'GTV', '2'), ('Motor Live', 'ML', '2'),
    ('Lumen', 'LU', '3'), ('Prime Stories', 'PS', '3'), ('Comedy Lane', 'CL', '3'), ('Cinema Max', 'CM', '3'),
    ('Puffin Kids', 'PK', '4'), ('Tiny Planet', 'TP', '4'),
    ('Wild Earth', 'WE', '5'), ('Deep Blue', 'DB', '5'), ('Time Machine', 'TM', '5'),
]
shows = {
    '1': ['Morning Briefing', 'Headlines', 'Business Hour', 'Weather Watch', 'The Interview', 'Evening News', 'Late Report', 'World Desk'],
    '2': ['Matchday Live', 'Highlights', 'The Locker Room', 'Race Weekend', 'Classic Matches', 'Training Ground', 'Sport Tonight'],
    '3': ['Kitchen Heroes', 'House Rescue', 'The Quiz Show', 'Stand-Up Night', 'Movie: Silver Lake', 'Road Trip', 'Talk at Ten'],
    '4': ['Puffin Adventures', 'Build It!', 'Story Time', 'Space Cadets', 'Little Explorers', 'Draw With Me'],
    '5': ['Ocean Giants', 'Desert Life', 'Inside the Volcano', 'Lost Cities', 'Polar Night', 'The Great Migration'],
}
live = []
for n, (name, short, cat) in enumerate(channels, start=1):
    logo(f'ch{n}.png', short, PALETTES[n % len(PALETTES)])
    live.append({'num': n, 'name': name, 'stream_id': 100 + n, 'stream_icon': f'/img/ch{n}.png', 'category_id': cat})

vod_cats = [('11', 'New Releases'), ('12', 'Drama'), ('13', 'Adventure'), ('14', 'Family')]
films = [
    ('The Quiet Harbour', '12', 'Drama', 2025), ('Paper Moons', '12', 'Drama', 2024), ('North of Nowhere', '13', 'Adventure', 2026),
    ('Glass Garden', '12', 'Drama', 2023), ('The Last Lighthouse', '13', 'Adventure', 2025), ('Summer of Kites', '14', 'Family', 2026),
    ('Cloud Riders', '13', 'Adventure', 2024), ('A Song for Mira', '12', 'Drama', 2026), ('The Clockmaker', '14', 'Family', 2025),
    ('Red Canyon', '13', 'Adventure', 2026), ('Velvet Night', '12', 'Drama', 2025), ('Little Giants', '14', 'Family', 2024),
    ('Beyond the Ice', '13', 'Adventure', 2026), ('Echoes', '12', 'Drama', 2026), ('The Map Room', '14', 'Family', 2026),
    ('Starfall', '13', 'Adventure', 2025), ('Blue Hour', '12', 'Drama', 2024), ('Pebble & Pine', '14', 'Family', 2026),
]
plots = [
    'A quiet fisherman finds a letter that changes everything he thought he knew about his family.',
    'Two old friends set out on one last journey across the mountains before winter closes the pass.',
    'A young inventor and her grandfather race to finish a machine that could save their small town.',
    'When the lights go out across the city, a night-shift nurse becomes the only link between strangers.',
]
vod = []
for n, (title, cat, genre, year) in enumerate(films, start=1):
    poster(f'film{n}.png', title, PALETTES[(n * 5) % len(PALETTES)], n)
    wide(f'film{n}-bg.png', PALETTES[(n * 5) % len(PALETTES)], 100 + n)
    vod.append({'num': n, 'name': title, 'stream_id': 1000 + n, 'stream_icon': f'/img/film{n}.png', 'category_id': cat,
                'container_extension': 'mp4', 'rating': round(6.5 + (n % 7) * 0.4, 1), 'year': str(year), 'genre': genre,
                'plot': plots[n % len(plots)], 'backdrop': f'/img/film{n}-bg.png', 'duration': 5400 + n * 240})
for x in vod[:6]: x['new'] = True

ser_cats = [('21', 'Drama Series'), ('22', 'Documentary Series'), ('23', 'Comedy')]
series_list = [
    ('Harbour Lights', '21'), ('The Long Winter', '21'), ('Wild Coasts', '22'), ('Kitchen Table', '23'),
    ('City of Bridges', '21'), ('Planet Below', '22'), ('Office Hours', '23'), ('The Archive', '21'),
    ('Rivers', '22'), ('Next Door', '23'),
]
series = []
for n, (title, cat) in enumerate(series_list, start=1):
    pal = PALETTES[(n * 3 + 1) % len(PALETTES)]
    poster(f'series{n}.png', title, pal, 200 + n)
    wide(f'series{n}-bg.png', pal, 300 + n)
    eps = {}
    for s in (1, 2, 3):
        eps[str(s)] = []
        for e in range(1, 9):
            eid = 5000 + n * 100 + s * 10 + e
            if n == 1: wide(f'ep{eid}.png', PALETTES[(s * 4 + e) % len(PALETTES)], eid, 640, 360)
            eps[str(s)].append({'id': str(eid), 'episode_num': e, 'season': s, 'title': f'{title} – Episode {e}',
                                'container_extension': 'mp4',
                                'info': {'movie_image': f'/img/ep{eid}.png' if n == 1 else f'/img/series{n}-bg.png',
                                         'plot': plots[(e + s) % len(plots)], 'duration_secs': 2700 + e * 60}})
    series.append({'num': n, 'name': title, 'series_id': 700 + n, 'cover': f'/img/series{n}.png', 'category_id': cat,
                   'backdrop_path': [f'/img/series{n}-bg.png'], 'plot': plots[n % len(plots)], 'genre': 'Drama' if cat == '21' else 'Documentary' if cat == '22' else 'Comedy',
                   'releaseDate': f'{2022 + n % 4}-03-01', 'rating': str(round(7 + (n % 5) * 0.4, 1)), 'episodes': eps})

json.dump({'live_cats': live_cats, 'live': live, 'shows': shows, 'vod_cats': vod_cats, 'vod': vod, 'ser_cats': ser_cats, 'series': series},
          open(os.path.join(HERE, 'catalog.json'), 'w', encoding='utf-8'), ensure_ascii=False)
print('channels', len(live), 'films', len(vod), 'series', len(series), 'images', len(os.listdir(IMG)))
