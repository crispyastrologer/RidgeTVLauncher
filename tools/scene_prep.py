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
BASE = {'mountains': 'ref-2', 'dunes': 'ref-1', 'skyline': 'ref-1', 'sea': 'ref-1'}
# Pictures edited after the four times were made: Sea at night without the lit windows in the cliff.
SOURCE = {'sea-night': 'sea-night-dark-cliff.jpg'}
# Crop window as fractions of the source (left, top, width); the height follows at 16:9.
# Skyline is zoomed in a little and moved right, so the shop and its lamp end up well left of the dock.
CROP = {'skyline': (0.104, 0.056, 0.896)}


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
    'dunes-day': {'sun': (1728, 600, 72)},
    'dunes-night': {'sun': (1740, 568, 40), 'lights': 'auto'},
    'dunes-sunset': {'sun': (1660, 592, 120)},
    'mountains-dawn': {'sun': (1672, 432, 40)},
    'mountains-day': {'sun': (1668, 384, 48)},
    'mountains-night': {'sun': (1752, 420, 33), 'lights': [(1436, 764)]},
    'mountains-sunset': {'sun': (1712, 392, 72)},
    'sea-dawn': {'sun': (1864, 460, 90)},
    'sea-day': {'sun': (1432, 376, 70)},
    'sea-night': {'sun': (1730, 474, 31)},
    'sea-sunset': {'sun': (1780, 508, 56)},
    'skyline-dawn': {'sun': (1672, 840, 56), 'lights': [(500, 760), (340, 880)]},
    'skyline-day': {},
    'skyline-night': {'sun': (1748, 732, 28), 'lights': [(500, 760), (340, 880), (1220, 932)], 'stars': (1250, 40, 1900, 600)},
    'skyline-sunset': {'sun': (1752, 672, 100), 'lights': [(500, 760), (340, 880), (1220, 932)]},
}
# Open water as a band of the screen (top, bottom): glints gather there under the sun or moon.
WATER = {'mountains': (705, 1060), 'sea': (640, 930)}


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
        if 'stars' in hand:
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
            img.save(os.path.join(OUT, key + '.jpg'), quality=86, optimize=True, progressive=True)
            alpha = snap(img, pm.skyline_mask(pm.sky_probability(model, processor, img) < 0.5))
            images[key], alphas[key] = img, alpha
            found[key] = spots(model, processor, img, scene, t, seed=len(found) + 1)
            # How bright the sky is behind the clock (0 to 1): the app shades bright skies so white digits read.
            lum = float(np.asarray(img.convert('L').crop((430, 200, 1500, 470)), dtype=np.float32).mean() / 255)
            found[key]['shade'] = round(min(0.5, max(0.0, 1 - 0.5 / lum)), 2) if lum > 0 else 0.0
            opts.append(options((alpha > 0.5).astype(np.float32)))
        # One clock for the whole scene, so it doesn't jump when the time of day changes: the best that
        # reads well on all four images, or in front of the scenery when none does.
        common = set.intersection(*(set(o) for o in opts))
        best = max(common, key=lambda c: sum(o[c][0] for o in opts)) if common else None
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
            cover = opts[list(images).index(key)][best][1]
            a = Image.fromarray((alphas[key] * 255).astype(np.uint8), 'L').resize((960, 540), Image.LANCZOS)
            Image.merge('LA', (Image.new('L', a.size, 0), a)).save(mask_path, optimize=True)
            result[key] = {'mask': True, 'clockTop': top, 'clockSize': size, 'cover': round(cover, 2), **found[key]}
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
