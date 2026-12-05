"""
Makes the foreground cut-outs that let the clock sit behind the scenery in the Photos wallpaper.

For each photo in app/src/main/assets/photos it:
  1. crops to 16:9 the way the TV does (centre crop),
  2. finds the sky with SegFormer (ADE20K classes; class 2 is sky),
  3. picks a clock height where the top of the digits is clear sky and only the bottom is tucked
     behind the scenery (or none, if no height reads well),
  4. writes app/src/main/assets/photo-masks/<name>.png (960 x 540, black with alpha = scenery in front of the clock)
     and app/src/main/assets/photo-clock.json,
  5. writes design/screens/photo-clock-review.jpg, a contact sheet of every photo with its clock.

Run once on a PC:  tools/.venv/Scripts/python tools/photo_masks.py [photo names to redo only those]
"""
import json
import os
import sys

import numpy as np
import torch
from PIL import Image, ImageDraw, ImageFilter, ImageFont
from transformers import SegformerForSemanticSegmentation, SegformerImageProcessor

ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
PHOTOS = os.path.join(ROOT, 'app', 'src', 'main', 'assets', 'photos')
MASKS = os.path.join(ROOT, 'app', 'src', 'main', 'assets', 'photo-masks')
CLOCK_JSON = os.path.join(ROOT, 'app', 'src', 'main', 'assets', 'photo-clock.json')
SHEET = os.path.join(ROOT, 'design', 'screens', 'photo-clock-review.jpg')
FONT = os.path.join(ROOT, 'app', 'src', 'main', 'res', 'font', 'doto.ttf')
MODEL = 'nvidia/segformer-b2-finetuned-ade-512-512'
CACHE = os.path.join(ROOT, 'tools', '.cache', 'hf')

W, H = 1920, 1080
SKY = 2
# The clock's digits on the 1920 x 1080 grid (measured on the TV): glyphs sit 92 px below the clock's
# top padding and are 248 px tall, spanning roughly x 430 to 1455.
GLYPH_OFFSET, GLYPH_H, X0, X1 = 92, 248, 430, 1455
DEFAULT_TOP = 130
# The mask edge is blurred by this many pixels (on 1920 x 1080), and the scenery in front of the clock is
# drawn this much see-through, so hidden parts of the digits still read faintly.
# Skyline masks: in each column, everything below the top of solid scenery is in front of the clock.
# A run of RUN scenery pixels counts as solid (so stars, haze and stray specks in the sky are ignored);
# the skyline is smoothed over SMOOTH columns and drawn with an EDGE-pixel anti-aliased edge.
RUN = 14
SMOOTH = 7
EDGE = 2.0
# Glyph top stays below the centred date and weather lines (they end at about y 145) and above the dock.
GLYPH_MIN, GLYPH_MAX = 175, 540
# Photos whose sky the model misreads (the Milky Way comes out as tall towers that punch holes in the
# digits): the clock goes in front of them.
NO_MASK = {'night-clear-3', 'dawn-rain-5', 'night-rain-3'}


def crop_16_9(img: Image.Image) -> Image.Image:
    w, h = img.size
    target = w * 9 / 16
    if h > target:
        top = int((h - target) / 2)
        img = img.crop((0, top, w, top + int(target)))
    else:
        width = h * 16 / 9
        left = int((w - width) / 2)
        img = img.crop((left, 0, left + int(width), h))
    return img.resize((W, H), Image.LANCZOS)


def sky_probability(model, processor, img: Image.Image) -> np.ndarray:
    inputs = processor(images=img, return_tensors='pt')
    with torch.no_grad():
        logits = model(**inputs).logits
    logits = torch.nn.functional.interpolate(logits, size=(H, W), mode='bilinear', align_corners=False)
    return torch.softmax(logits, dim=1)[0, SKY].numpy()


def skyline_mask(scenery: np.ndarray) -> np.ndarray:
    """1 below the skyline, 0 above it, with a smooth anti-aliased edge and no holes."""
    h, w = scenery.shape
    c = np.vstack([np.zeros((1, w), np.int32), np.cumsum(scenery, axis=0, dtype=np.int32)])
    solid = (c[RUN:] - c[:-RUN]) >= RUN          # rows where RUN scenery pixels start, per column
    top = np.where(solid.any(axis=0), solid.argmax(axis=0), h).astype(np.float32)
    # Smooth the line: a median removes single-column spikes, then a short average softens steps.
    pad = SMOOTH // 2
    padded = np.pad(top, pad, mode='edge')
    med = np.median(np.lib.stride_tricks.sliding_window_view(padded, SMOOTH), axis=1)
    k = np.ones(3) / 3
    smooth = np.convolve(np.pad(med, 1, mode='edge'), k, mode='valid')
    ys = np.arange(h, dtype=np.float32)[:, None]
    return np.clip((ys - smooth[None, :]) / EDGE + 0.5, 0, 1)


def choose_clock(fg: np.ndarray):
    """Best (top padding, font size, overlap), or None. fg is 1 where scenery is in front.

    A smaller clock suits photos whose clear sky is shallow; the full size is preferred.
    """
    best = None
    centre = (X0 + X1) / 2
    for size in (360, 320, 280, 240):
        k = size / 360
        gh, half, offset = int(GLYPH_H * k), (X1 - X0) / 2 * k, GLYPH_OFFSET * k
        x0, x1 = int(centre - half), int(centre + half)
        for g0 in range(GLYPH_MIN, GLYPH_MAX + 1, 5):
            region = fg[g0:g0 + gh, x0:x1]
            cut = int(gh * 0.7)
            top_cover = region[:cut].mean()
            bottom_cover = region[cut:].mean()
            if top_cover > 0.06 or region.mean() > 0.22 or not 0.12 <= bottom_cover <= 0.5:
                continue
            score = -abs(bottom_cover - 0.3) - abs(g0 - (DEFAULT_TOP + GLYPH_OFFSET)) / 3000 - (360 - size) / 400
            if best is None or score > best[0]:
                best = (score, int(round(g0 - offset)), size, float(bottom_cover))
    return None if best is None else best[1:]


def clock_font(size: int):
    f = ImageFont.truetype(FONT, size)
    try:
        axes = f.get_variation_axes()
        values = [900 if b'eight' in (a.get('name') or b'') else a.get('default', 0) for a in axes]
        f.set_variation_by_axes(values)
    except Exception:
        pass  # Variable font support missing: the preview uses the default weight.
    return f


def render_preview(img: Image.Image, alpha: np.ndarray | None, top: int, label: str, size: int = 360) -> Image.Image:
    base = img.copy().convert('RGBA')
    shade = Image.new('RGBA', base.size, (0, 0, 0, 0))
    d = ImageDraw.Draw(shade)
    for y in range(H):  # the TV's top and bottom scrim, roughly
        a = 0.6 - (0.45 * y / (0.35 * H)) if y < 0.35 * H else (0.15 if y < 0.6 * H else 0.15 + 0.6 * (y - 0.6 * H) / (0.4 * H))
        d.line([(0, y), (W, y)], fill=(0, 0, 0, int(255 * max(0, min(1, a)))))
    base = Image.alpha_composite(base, shade)
    text = Image.new('RGBA', base.size, (0, 0, 0, 0))
    td = ImageDraw.Draw(text)
    font = clock_font(size)
    bbox = td.textbbox((0, 0), '20:37', font=font)
    td.text(((W - (bbox[2] - bbox[0])) / 2 - bbox[0], top + GLYPH_OFFSET * size / 360 - bbox[1]), '20:37', font=font, fill=(242, 242, 240, 255))
    base = Image.alpha_composite(base, text)
    if alpha is not None:
        fg = Image.alpha_composite(img.convert('RGBA'), shade)
        fg.putalpha(Image.fromarray((alpha * 255).astype(np.uint8)))
        base = Image.alpha_composite(base, fg)
    thumb = base.convert('RGB').resize((480, 270), Image.LANCZOS)
    ImageDraw.Draw(thumb).text((8, 250), label, fill=(255, 59, 31))
    return thumb


def main():
    os.makedirs(MASKS, exist_ok=True)
    processor = SegformerImageProcessor.from_pretrained(MODEL, cache_dir=CACHE)
    model = SegformerForSemanticSegmentation.from_pretrained(MODEL, cache_dir=CACHE).eval()
    names = sorted(n for n in os.listdir(PHOTOS) if n.endswith('.jpg'))
    only = set(sys.argv[1:])
    result, thumbs = {}, []
    for n in names:
        key = n[:-4]
        if only and key not in only:
            continue
        img = crop_16_9(Image.open(os.path.join(PHOTOS, n)).convert('RGB'))
        p_sky = sky_probability(model, processor, img)
        # Placement uses a firm edge; what the TV draws is softer (see FEATHER and SHOW_THROUGH).
        alpha = skyline_mask(p_sky < 0.5)
        fg = (alpha > 0.5).astype(np.float32)
        choice = None if key in NO_MASK else choose_clock(fg)
        if choice is None:
            stale = os.path.join(MASKS, key + '.png')
            if os.path.exists(stale):
                os.remove(stale)
            result[key] = {'mask': False, 'clockTop': DEFAULT_TOP}
            thumbs.append(render_preview(img, None, DEFAULT_TOP, f'{key}  clock in front'))
            why = 'left without a mask' if key in NO_MASK else 'no good height'
            print(f'{key}: {why}, clock in front')
            continue
        top, size, cover = choice
        a = Image.fromarray((alpha * 255).astype(np.uint8), 'L').resize((960, 540), Image.LANCZOS)
        black = Image.new('L', a.size, 0)
        Image.merge('LA', (black, a)).save(os.path.join(MASKS, key + '.png'), optimize=True)
        result[key] = {'mask': True, 'clockTop': int(top), 'clockSize': size, 'cover': round(cover, 2)}
        thumbs.append(render_preview(img, alpha, int(top), f'{key}  top {top}  size {size}  overlap {cover:.0%}', size))
        print(f'{key}: clock top {top}, size {size}, bottom overlap {cover:.0%}')
    # With photo names given, only those are redone and merged into the existing placements.
    if only and os.path.exists(CLOCK_JSON):
        with open(CLOCK_JSON, encoding='utf-8') as f:
            result = {**json.load(f), **result}
    with open(CLOCK_JSON, 'w', encoding='utf-8', newline='\r\n') as f:   # the file is kept with CRLF
        json.dump(result, f, indent=1, sort_keys=True)
    cols = 5
    rows = (len(thumbs) + cols - 1) // cols
    sheet = Image.new('RGB', (cols * 480 + (cols + 1) * 8, rows * 270 + (rows + 1) * 8), (10, 10, 10))
    for i, t in enumerate(thumbs):
        sheet.paste(t, (8 + (i % cols) * 488, 8 + (i // cols) * 278))
    sheet.save(SHEET, quality=82)
    print('masks', sum(1 for v in result.values() if v['mask']), 'of', len(result), '| sheet', SHEET)


if __name__ == '__main__':
    main()
