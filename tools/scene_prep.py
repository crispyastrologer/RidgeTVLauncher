"""
Puts the four drawn scenes (made with tools/scene_gen.py) into the app.

For each scene and time of day it:
  1. takes design/scene-lab/generated/<scene>-<time>-from-<base>.jpg,
  2. crops it (each scene has its own window, see CROP) and resizes it to 1920 x 1080,
  3. saves app/src/main/assets/scenes/<scene>-<time>.jpg,
  4. finds the sky with the same model and rules as tools/photo_masks.py, picks the clock's height and
     writes app/src/main/assets/scenes/<scene>-<time>-mask.png (960 x 540, alpha = scenery in front of the clock),
  5. finds what the app animates: the sun or moon, the clear sky (stars at night), the water (glints)
     and small warm lights (lamps, lanterns, windows),
  6. writes app/src/main/assets/scenes/scenes.json (clock placement and those spots, on the 1920 x 1080 grid)
     and a review sheet design/screens/scene-clock-review.jpg.

Run on a PC:  tools/.venv/Scripts/python tools/scene_prep.py [scene names to redo only those]
"""
import json
import os
import sys

import numpy as np
import torch
from PIL import Image, ImageFilter
from transformers import SegformerForSemanticSegmentation, SegformerImageProcessor

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
import photo_masks as pm  # noqa: E402

ROOT = pm.ROOT
SRC = os.path.join(ROOT, 'design', 'scene-lab', 'generated')
OUT = os.path.join(ROOT, 'app', 'src', 'main', 'assets', 'scenes')
SHEET = os.path.join(ROOT, 'design', 'screens', 'scene-clock-review.jpg')
TIMES = ['dawn', 'day', 'sunset', 'night']
# The chosen take of each scene, that the four times of day were made from.
# The scenes in the app (set 2, 19 December). The first set (mountains: 'ref-4', dunes: 'ref-1', skyline: 'ref-3',
# sea: 'ref-2') is kept, ready to use, in design/scene-lab/old-scenes; put those back here to prepare it again.
BASE = {'outpost': 'set2', 'observatory': 'set2', 'coast': 'set2', 'city': 'set2'}
# Pictures that aren't a made variant: the household's own pictures the other three times were made from
# (Skyline at night, Sea at sunset, Dunes by day and at night: the same drawing, the sun and moon on the left).
SOURCE = {'skyline-night': 'skyline-ref-3.jpg', 'sea-sunset': 'sea-ref-2.jpg', 'dunes-night': 'dunes-night-own.jpg',
          'dunes-day': 'dunes-day-own.jpg', 'city-day': 'city-day-from-video.jpg',
          'city-night': 'city-night-from-video.jpg', 'city-sunset': 'city-sunset-from-video.jpg',
          'city-dawn': 'city-dawn-from-video.jpg', 'outpost-day': 'outpost-day-from-video.jpg',
          'outpost-night': 'outpost-night-from-video.jpg', 'observatory-day': 'observatory-day-from-video.jpg',
          'observatory-sunset': 'observatory-sunset-from-video.jpg', 'observatory-night': 'observatory-night-from-video.jpg',
          'coast-day': 'coast-day-from-video.jpg', 'coast-sunset': 'coast-sunset-from-video.jpg',
          'coast-night': 'coast-night-from-video.jpg'}
# Times of day that play a video (made by tools/scene_video.py; its first frame is the still above). Ridge draws
# none of its own movement over them. Outpost's are cleaned of what Gemini got wrong (night: an aurora that faded
# in and the snowcat's tracks; day: a ship that faded out on the water), and Observatory's night of two streaking
# satellites; the Gemini takes are in set2/video (*-gemini.mp4).
VIDEO = {'city-day', 'city-sunset', 'city-night', 'outpost-day', 'outpost-night', 'observatory-day', 'observatory-sunset',
         'observatory-night', 'coast-day', 'coast-sunset', 'coast-night'}
# Cut-outs drawn by hand (white = in front of the clock), used as they are for every time of the scene, so all
# four must share one framing. City is London (set2/video); its dawn is for now a still of the sunset video. The app cuts
# them out of the clock rather than laying a still over it, so whatever moves there (the train) stays in front.
MASK_FILE = {'city': 'set2/city-mask.png'}
# Crop window as fractions of the source (left, top, width); the height follows at 16:9.
CROP = {}
# The picture whose sky the model reads best; its outline is used for all four times of that scene (snapped to
# each picture's own edge), as the model takes warm dawn and sunset skies for land. The four share one drawing.
REF = {'dunes': 'night'}
# How far above and below that outline each picture's own edge may lie: Dunes' far hills differ between its
# pictures.
REF_REACH = {'dunes': (60, 120)}
# The highest the land reaches (screen pixels): the edge is never looked for above it, where thin clouds are.
LAND_TOP = {'dunes': 0, 'sea': 355, 'mountains': 290, 'skyline': 200, 'outpost': 300, 'observatory': 400, 'coast': 400, 'city': 180}
# How strong a change of colour counts as an edge: Dunes' far dunes are faint; Sea's sunset sky has faint bands.
EDGE = {'dunes': 16, 'sea': 24, 'mountains': 12, 'skyline': 18, 'outpost': 14, 'observatory': 14, 'coast': 14, 'city': 14}
# Scenes cut out by fill() rather than trace(), with the row from which everything is land (the sea's horizon
# lies just below it), as the arch, the needle and Skyline's lamp are too thin for a column trace.
FILL = {'sea': 600, 'mountains': 660, 'skyline': 790, 'outpost': 700, 'observatory': 700, 'coast': 640, 'city': 830}
# Clock placed by hand (size, glyph top) where the automatic choice doesn't suit, or 'front' for the clock in
# front of everything: Observatory's mesa is only under the middle digits; City's clock sits low, behind the bridge
# and the edge of the tower (the household's mockup, design/scene-lab/set2/city-mockup.webp).
CLOCK = {'observatory': (360, 255), 'city': (320, 368)}
# How far the clock sits off centre (screen pixels, negative is left): City's Shard is wide at the digits'
# height, so the clock moves left until only the edge of a wide time's last digit goes behind it.
CLOCK_SHIFT = {}
# Cut-outs borrowed from another time of the same scene, where the land is too dark to find (the four line up).
MASK_FROM = {'observatory-night': 'observatory-day'}
# Suns moved after cropping, so they don't sit behind the digits: the box around the sun and its reflection on
# the water (left, top, right, bottom) and how far it moves (right, down). Sea at sunset: from under the "7".
MOVE_SUN = {'sea-sunset': (1238, 380, 1518, 1040, 340, 0)}


def crop(img: Image.Image, scene: str) -> Image.Image:
    w, h = img.size
    if scene in CROP:
        fl, ft, fw = CROP[scene]
        cw = fw * w
        ch = cw * 9 / 16
        x0, y0 = fl * w, ft * h
        img = img.crop((int(x0), int(y0), int(x0 + cw), int(min(h, y0 + ch))))
        return img.resize((pm.W, pm.H), Image.LANCZOS)
    return pm.crop_16_9(img)


def move_sun(img: Image.Image, key: str) -> Image.Image:
    """Paint the sun (and its path on the water) out where it is and in again at its new place. The drawn sky and
    sea change from top to bottom far more than across, so each row of the box is refilled by blending the colours
    on either side of it; the sun is what it adds to that, and is added again at the new place."""
    if key not in MOVE_SUN:
        return img
    x0, y0, x1, y1, dx, dy = MOVE_SUN[key]
    a = np.asarray(img, dtype=np.float32).copy()
    left = a[y0:y1, x0 - 12:x0 - 4].mean(axis=1)
    right = a[y0:y1, x1 + 4:x1 + 12].mean(axis=1)
    w = np.linspace(0, 1, x1 - x0, dtype=np.float32)[None, :, None]
    base = left[:, None] * (1 - w) + right[:, None] * w
    sun = np.clip(a[y0:y1, x0:x1] - base, 0, None)
    # Keep the picture's fine grain and the horizon's edge: the same rows' texture from just left of the box.
    grain = a[y0:y1, 2 * x0 - x1 - 20:x0 - 20]
    grain = grain - np.asarray(Image.fromarray(grain.astype(np.uint8)).filter(ImageFilter.GaussianBlur(4)), dtype=np.float32)
    yy, xx = np.mgrid[y0:y1, x0:x1]
    edge = np.minimum.reduce([xx - x0, x1 - 1 - xx, yy - y0, y1 - 1 - yy]).astype(np.float32)
    soft = np.clip(edge / 40, 0, 1)[..., None]
    a[y0:y1, x0:x1] = a[y0:y1, x0:x1] * (1 - soft) + (base + grain) * soft
    a[y0 + dy:y1 + dy, x0 + dx:x1 + dx] += sun * soft
    return Image.fromarray(np.clip(a, 0, 255).round().astype(np.uint8))


def trace(img: Image.Image, alpha: np.ndarray, up: int = 60, down: int = 120, edge: float = 16, ceiling: int = 0) -> np.ndarray:
    """For scenes whose four pictures share one outline (REF): in each column, the first clear change of colour
    below the sky, from [up] pixels above that outline to [down] below it, as the pictures differ a little
    (night may have hills the others lack). The drawn sky changes by less than 12 between rows; edges by more."""
    h, w = alpha.shape
    top = np.where((alpha > 0.5).any(axis=0), (alpha > 0.5).argmax(axis=0), h)
    # The model sometimes takes a star for land: a 15-column median of the shared outline drops those spikes.
    top = np.median(np.lib.stride_tricks.sliding_window_view(np.pad(top, 7, mode='edge'), 15), axis=1).astype(int)
    a = np.asarray(img.filter(ImageFilter.GaussianBlur(1.2)), dtype=np.float32)
    # Steep edges (a cliff's side) change little from row to row, so take the larger of both directions.
    diff = np.zeros((h, w), np.float32)
    diff[1:-1] = np.abs(a[2:] - a[:-2]).sum(axis=2)
    across = np.zeros((h, w), np.float32)
    across[:, 1:-1] = np.abs(a[:, 2:] - a[:, :-2]).sum(axis=2)
    diff = np.maximum(diff, across)
    # Columns with no edge near the shared outline (where that outline itself strays) take their neighbours' line.
    line = np.full(w, np.nan, np.float32)
    line[top >= h] = h
    for x in range(w):
        t = top[x]
        if t >= h:
            continue
        y0, y1 = max(1, ceiling, t - up), min(h - 1, t + down)
        # The land stays a different colour below its edge; a star is sky again a few pixels down.
        for y in y0 + np.flatnonzero(diff[y0:y1, x] >= edge):
            if np.abs(a[min(h - 1, y + 12), x] - a[max(0, y - 8), x]).sum() >= edge:
                line[x] = y + int(np.argmax(diff[y:y + 4, x]))
                break
    found = ~np.isnan(line)
    line = np.interp(np.arange(w), np.flatnonzero(found), line[found]).astype(np.float32) if found.any() else top.astype(np.float32)
    # Stars and single columns make spikes a few pixels wide; a 9-column median removes them, then a short
    # average smooths the steps without softening the drawn corners much.
    pad = 4
    line = np.median(np.lib.stride_tricks.sliding_window_view(np.pad(line, pad, mode='edge'), 2 * pad + 1), axis=1)
    line = np.convolve(np.pad(line, 1, mode='edge'), np.ones(3) / 3, mode='valid')
    ys = np.arange(h, dtype=np.float32)[:, None]
    return np.clip((ys - line[None, :]) / 1.5 + 0.5, 0, 1)


def grow(seed: np.ndarray, open_: np.ndarray) -> np.ndarray:
    """Everything in [open_] that a 4-neighbour path through [open_] links to [seed]."""
    reached = seed & open_
    while True:
        n = reached.copy()
        n[1:] |= reached[:-1]
        n[:-1] |= reached[1:]
        n[:, 1:] |= reached[:, :-1]
        n[:, :-1] |= reached[:, 1:]
        n &= open_
        if (n == reached).all():
            return reached
        reached = n


def fill(img: Image.Image, edge: float, ceiling: int, floor: int) -> np.ndarray:
    """For thin shapes a column trace smooths away (Sea's arch and needle): the sky is everything linked to
    the top of the picture without crossing a change of colour of [edge] or more; the land is what is left
    and touches [floor] (stars and thin clouds don't). Above [ceiling] is always sky, from [floor] down land."""
    a = np.asarray(img.filter(ImageFilter.GaussianBlur(1.2)), dtype=np.float32)
    h, w = a.shape[:2]
    diff = np.zeros((h, w), np.float32)
    diff[1:-1] = np.abs(a[2:] - a[:-2]).sum(axis=2)
    across = np.zeros((h, w), np.float32)
    across[:, 1:-1] = np.abs(a[:, 2:] - a[:, :-2]).sum(axis=2)
    open_ = np.maximum(diff, across) < edge
    open_[:ceiling] = True
    open_[floor:] = False
    top = np.zeros((h, w), bool)
    top[0] = True
    sky = grow(top, open_)
    bottom = np.zeros((h, w), bool)
    bottom[floor:] = True
    land = grow(bottom, ~sky)
    # A soft pixel at the edge, as drawn art has.
    m = Image.fromarray((land * 255).astype(np.uint8), 'L').filter(ImageFilter.GaussianBlur(0.8))
    return np.asarray(m, dtype=np.float32) / 255


def snap(img: Image.Image, alpha: np.ndarray, reach: int = 18) -> np.ndarray:
    """The model's skyline is a little rough; drawn art has a crisp edge. In each column, move the line to
    the strongest change of colour within [reach] pixels of it, then build the mask again from that line."""
    h, w = alpha.shape
    top = np.where((alpha > 0.5).any(axis=0), (alpha > 0.5).argmax(axis=0), h)
    a = np.asarray(img.filter(ImageFilter.GaussianBlur(1.5)), dtype=np.float32)
    diff = np.zeros((h, w), np.float32)
    diff[1:] = np.abs(a[1:] - a[:-1]).sum(axis=2)
    line = top.astype(np.float32)
    for x in range(w):
        t = top[x]
        if t >= h:
            continue
        y0, y1 = max(1, t - reach), min(h - 1, t + reach)
        line[x] = y0 + int(np.argmax(diff[y0:y1, x]))
    # A short median keeps one stray column from making a notch; the edge stays crisp.
    pad = 2
    padded = np.pad(line, pad, mode='edge')
    line = np.median(np.lib.stride_tricks.sliding_window_view(padded, 2 * pad + 1), axis=1)
    ys = np.arange(h, dtype=np.float32)[:, None]
    return np.clip((ys - line[None, :]) / 1.5 + 0.5, 0, 1)


GW, GH = 480, 270           # stars are found on this grid; 4 x smaller than the screen
SCALE = pm.W / GW

# What the app animates, placed by hand on the 1920 x 1080 grid (after CROP): the sun or moon (x, y, radius),
# small warm lights (lamps, lanterns, doorways, headlights; 'auto' finds them), and for skyline at night the
# patch of sky for stars (the model doesn't see sky between the towers).
SPOTS = {
    'dunes-dawn': {'sun': (1680, 608, 100)},
    'dunes-day': {'sun': (433, 328, 40)},
    'dunes-night': {'sun': (188, 562, 34), 'lights': [(96, 693), (838, 713), (882, 725), (1084, 786), (1149, 748), (1176, 739), (1757, 696), (1795, 695)]},
    'dunes-sunset': {'sun': (1660, 592, 120)},
    'mountains-dawn': {'sun': (1426, 457, 42)},
    'mountains-day': {'sun': (1475, 193, 35)},
    'mountains-night': {'sun': (1480, 352, 28), 'lights': [(992, 725)]},
    'mountains-sunset': {'sun': (1416, 455, 50)},
    'sea-dawn': {'sun': (1680, 600, 67)},
    'sea-day': {'sun': (1597, 165, 36)},
    'sea-night': {'sun': (1718, 574, 36)},
    'sea-sunset': {'sun': (1718, 521, 79)},
    'observatory-dawn': {'lights': [(1306, 694)]},
    'observatory-day': {'lights': [(1306, 687), (1651, 468)]},
    'observatory-night': {'lights': [(1309, 684), (1668, 734)]},
    'observatory-sunset': {'sun': (1728, 571, 46), 'lights': [(1310, 686)]},
    'coast-dawn': {'sun': (235, 545, 45), 'lights': [(342, 352)]},
    'coast-day': {'lights': [(339, 355)]},
    'coast-night': {'lights': [(342, 346)]},
    'coast-sunset': {'sun': (237, 543, 46), 'lights': [(338, 354)]},
    'city-dawn': {'lights': [(1344, 102)]},
    'city-day': {'lights': [(1452, 111)]},
    'city-night': {'lights': 'auto'},
    'city-sunset': {'sun': (1690, 614, 55), 'lights': [(1451, 102)]},
    'outpost-dawn': {'lights': [(355, 260)]},
    'outpost-day': {'lights': [(355, 260)]},
    'outpost-night': {'lights': [(355, 260), (603, 485)]},
    'outpost-sunset': {'sun': (194, 540, 38), 'lights': [(355, 260)]},
    'skyline-dawn': {'lights': 'street'},
    'skyline-day': {'lights': [(915, 660)]},
    'skyline-night': {'stars': 'none', 'lights': 'street'},
    'skyline-sunset': {'lights': 'street'},
}
# Skyline's lights when its street lamps are on: the big lamp (in front of the clock), the doorway, the sign, the
# notice board and the kiosk, the four lamps down the street, the taxi's roof light and headlights. The sun is in the
# fog in every picture, so there is no sun glow.
STREET = [(1202, 234), (915, 660), (1075, 645), (998, 684), (1043, 712), (1104, 571), (1505, 582), (1363, 622),
          (1296, 646), (1425, 715), (1412, 765), (1496, 756)]
# Open water as a band of the screen (top, bottom): glints gather there under the sun or moon.
WATER = {'mountains': (680, 1060), 'sea': (640, 930), 'coast': (610, 860), 'city': (840, 1040)}


def local_max(a: np.ndarray, k: int) -> np.ndarray:
    pad = k // 2
    win = np.lib.stride_tricks.sliding_window_view(np.pad(a, pad, mode='edge'), (k, k))
    return a >= win.max(axis=(2, 3))


def spots(model, processor, img: Image.Image, scene: str, slot: str, seed: int) -> dict:
    """Where the app's gentle animations go on this picture."""
    rnd = np.random.default_rng(seed)
    hand = SPOTS[f'{scene}-{slot}']
    small = np.asarray(img.resize((GW, GH), Image.LANCZOS).filter(ImageFilter.GaussianBlur(1)), dtype=np.float32)
    lum = small @ np.array([0.299, 0.587, 0.114], np.float32)
    ys, xs = np.mgrid[0:GH, 0:GW]
    out = {}
    sun = hand.get('sun')
    if sun:
        x, y, r = sun
        k = max(2, r // 8)
        c = np.asarray(img, dtype=np.float32)[y - k:y + k, max(0, x - k):x + k].reshape(-1, 3).mean(axis=0)
        out['sun'] = [x, y, r, '#%02X%02X%02X' % tuple(int(v) for v in c)]

    if slot == 'night':
        if hand.get('stars') == 'none':
            pass   # a foggy night
        elif 'stars' in hand:
            x0, y0, x1, y1 = hand['stars']
            out['stars'] = [[int(rnd.uniform(x0, x1)), int(rnd.uniform(y0, y1)), round(float(rnd.uniform(1.2, 2.6)), 1)] for _ in range(30)]
        else:
            with torch.no_grad():
                logits = model(**processor(images=img, return_tensors='pt')).logits
            sky = torch.softmax(torch.nn.functional.interpolate(logits, size=(GH, GW), mode='bilinear', align_corners=False), dim=1)[0, pm.SKY].numpy()
            ok = (sky > 0.9) & (ys < GH * 0.55)
            if sun:
                ok &= (xs - sun[0] / SCALE) ** 2 + (ys - sun[1] / SCALE) ** 2 > (sun[2] / SCALE + 14) ** 2
            cand = np.argwhere(ok)
            if len(cand):
                pick = cand[rnd.choice(len(cand), size=min(48, len(cand)), replace=False)]
                out['stars'] = [[round(x * SCALE), round(y * SCALE), round(float(rnd.uniform(1.2, 2.6)), 1)] for y, x in pick]

    if scene in WATER:
        top, bottom = WATER[scene]
        cx = sun[0] if sun else pm.W * 0.7
        glints = []
        while len(glints) < 40:
            y = top + (bottom - top) * rnd.random() ** 1.6       # more near the horizon, where the light lies
            depth = (y - top) / (bottom - top)
            x = rnd.normal(cx, 40 + 170 * depth)
            if 0 <= x < pm.W:
                glints.append([int(x), int(y), int(8 + 30 * depth * rnd.uniform(.6, 1.2))])
        out['glints'] = sorted(glints, key=lambda g: g[1])

    lights = hand.get('lights')
    if lights == 'street':
        lights = STREET
    if lights == 'auto':
        r, g, b = small[..., 0], small[..., 1], small[..., 2]
        warm = (r > 150) & (r - b > 60) & (lum > 110) & (ys > GH * 0.45) & local_max(lum, 7)
        found = sorted(((float(lum[y, x]), int(x), int(y)) for y, x in np.argwhere(warm)), reverse=True)
        lights = []
        for _, x, y in found:
            x, y = x * SCALE, y * SCALE
            if all((x - lx) ** 2 + (y - ly) ** 2 > 40 ** 2 for lx, ly in lights):
                lights.append((int(x), int(y)))
            if len(lights) == 12:
                break
    if lights:
        out['lights'] = [list(l) for l in lights]
    return out


def options(fg: np.ndarray) -> dict:
    """Every clock (size, glyph top) that reads well on this image, with its score; the rules of
    photo_masks.choose_clock."""
    out = {}
    centre = (pm.X0 + pm.X1) / 2
    for size in (360, 320, 280):
        k = size / 360
        gh, half = int(pm.GLYPH_H * k), (pm.X1 - pm.X0) / 2 * k
        x0, x1 = int(centre - half), int(centre + half)
        for g0 in range(pm.GLYPH_MIN, pm.GLYPH_MAX + 1, 5):
            region = fg[g0:g0 + gh, x0:x1]
            cut = int(gh * 0.7)
            top_cover, bottom_cover = region[:cut].mean(), region[cut:].mean()
            if top_cover > 0.06 or region.mean() > 0.22 or not 0.1 <= bottom_cover <= 0.5:
                continue
            out[(size, g0)] = (-abs(bottom_cover - 0.3) - abs(g0 - (pm.DEFAULT_TOP + pm.GLYPH_OFFSET)) / 3000
                               - (360 - size) / 400, float(bottom_cover))
    return out


def main():
    os.makedirs(OUT, exist_ok=True)
    processor = SegformerImageProcessor.from_pretrained(pm.MODEL, cache_dir=pm.CACHE)
    model = SegformerForSemanticSegmentation.from_pretrained(pm.MODEL, cache_dir=pm.CACHE).eval()
    only = set(sys.argv[1:])
    result, thumbs = {}, []
    for scene, base in BASE.items():
        if only and scene not in only:
            continue
        images, alphas, opts, found = {}, {}, [], {}
        for t in TIMES:
            key = f'{scene}-{t}'
            img = crop(Image.open(os.path.join(SRC, SOURCE.get(key, f'{key}-from-{base}.jpg'))).convert('RGB'), scene)
            img = move_sun(img, key)
            img.save(os.path.join(OUT, key + '.jpg'), quality=86, optimize=True, progressive=True)
            images[key] = img
        ref = None
        if scene in REF:
            r = images[f'{scene}-{REF[scene]}']
            ref = pm.skyline_mask(pm.sky_probability(model, processor, r) < 0.5)
        for t in TIMES:
            key = f'{scene}-{t}'
            img = images[key]
            if scene in FILL:
                alpha = fill(img, EDGE[scene], LAND_TOP[scene], FILL[scene])
            elif scene in REF:
                alpha = trace(img, ref, *REF_REACH[scene], edge=EDGE[scene], ceiling=LAND_TOP[scene])
            else:
                alpha = snap(img, pm.skyline_mask(pm.sky_probability(model, processor, img) < 0.5))
            alphas[key] = alpha
            found[key] = {} if key in VIDEO else spots(model, processor, img, scene, t, seed=len(found) + 1)
            # How bright the sky is behind the clock (0 to 1): the app shades bright skies so white digits read.
            lum = float(np.asarray(img.convert('L').crop((430, 200, 1500, 470)), dtype=np.float32).mean() / 255)
            found[key]['shade'] = round(min(0.5, max(0.0, 1 - 0.5 / lum)), 2) if lum > 0 else 0.0
            opts.append(options((alpha > 0.5).astype(np.float32)))
        for key, src in MASK_FROM.items():
            if key in alphas and src in alphas:
                alphas[key] = alphas[src]
                opts[list(images).index(key)] = options((alphas[key] > 0.5).astype(np.float32))
        # One clock for the whole scene, so it doesn't jump when the time of day changes: the best that
        # reads well on all four images, or in front of the scenery when none does.
        common = set.intersection(*(set(o) for o in opts))
        best = max(common, key=lambda c: sum(o[c][0] for o in opts)) if common else None
        if scene in CLOCK:
            best = None if CLOCK[scene] == 'front' else CLOCK[scene]
            if best:
                size, g0 = best
                k = size / 360
                gh, half = int(pm.GLYPH_H * k), (pm.X1 - pm.X0) / 2 * k
                c = (pm.X0 + pm.X1) / 2
                for o, a in zip(opts, alphas.values()):
                    o.setdefault(best, (0.0, float((a[g0 + int(gh * 0.7):g0 + gh, int(c - half):int(c + half)] > 0.5).mean())))
        for key, img in images.items():
            mask_path = os.path.join(OUT, key + '-mask.png')
            if best is None:
                if os.path.exists(mask_path):
                    os.remove(mask_path)
                result[key] = {'mask': False, 'clockTop': pm.DEFAULT_TOP, 'clockSize': 360, **found[key]}
                thumbs.append(pm.render_preview(img, None, pm.DEFAULT_TOP, f'{key}  clock in front'))
                continue
            size, g0 = best
            top = int(round(g0 - pm.GLYPH_OFFSET * size / 360))
            if scene in MASK_FILE:
                own = Image.open(os.path.join(ROOT, 'design', 'scene-lab', MASK_FILE[scene])).convert('L')
                alphas[key] = np.asarray(own.resize((pm.W, pm.H), Image.LANCZOS), np.float32) / 255
            if key in VIDEO:
                # The app cuts the cut-out out of the clock rather than laying a still over it, so the video shows
                # through it whole; whatever moves in front of the digits (City's train, Outpost's snowcat) is traced
                # frame by frame by tools/scene_train.py and cut out in step with the video.
                found[key]['video'] = f'scenes/{key}.mp4'
                if os.path.exists(os.path.join(ROOT, 'app', 'src', 'main', 'assets', 'scenes', f'{key}-train.json')):
                    found[key]['train'] = f'scenes/{key}-train.json'
            cover = opts[list(images).index(key)][best][1]
            a = Image.fromarray((alphas[key] * 255).astype(np.uint8), 'L').resize((960, 540), Image.LANCZOS)
            Image.merge('LA', (Image.new('L', a.size, 0), a)).save(mask_path, optimize=True)
            result[key] = {'mask': True, 'clockTop': top, 'clockSize': size, 'cover': round(cover, 2), **found[key]}
            if scene in CLOCK_SHIFT:
                result[key]['clockShift'] = CLOCK_SHIFT[scene]
            thumbs.append(pm.render_preview(img, alphas[key], top, f'{key}  top {top}  size {size}  overlap {cover:.0%}', size))
        print(scene, 'clock in front' if best is None else f'clock size {best[0]}, glyph top {best[1]}')
    path = os.path.join(OUT, 'scenes.json')
    if only and os.path.exists(path):
        with open(path, encoding='utf-8') as f:
            result = {**json.load(f), **result}
    with open(path, 'w', encoding='utf-8', newline='\n') as f:
        # One line per picture keeps the file short and its diffs readable.
        lines = [f' "{k}": {json.dumps(result[k], separators=(",", ":"))}' for k in sorted(result)]
        f.write('{\n' + ',\n'.join(lines) + '\n}\n')
    cols = 4
    rows = (len(thumbs) + cols - 1) // cols
    sheet = Image.new('RGB', (cols * 480 + (cols + 1) * 8, rows * 270 + (rows + 1) * 8), (10, 10, 10))
    for i, th in enumerate(thumbs):
        sheet.paste(th, (8 + (i % cols) * 488, 8 + (i // cols) * 278))
    sheet.save(SHEET, quality=82)
    print('sheet', SHEET)


if __name__ == '__main__':
    main()
