"""Traces whatever moves in front of a video scene's clock (City's train), frame by frame.

    tools/.venv/Scripts/python tools/scene_train.py city-night [city-day ...]

Run it after scene_video.py made the loop (assets/scenes/<key>.mp4), then scene_prep.py. Each video needs its own
trace: the train's timing differs between them.

How: in each frame, the train is where the picture differs from the empty scene (each pixel's median over the
loop), on or just above the scenery's cut-out, at the video's own resolution. Each frame's shape is feathered a
little (FEATHER). Also tried and dropped: Meta's SAM 2.1 (a rounder outline that lost the back of the train) and
the same shapes as smoothed vector outlines (rounder too, and hard-edged).

It writes:
  app/src/main/assets/scenes/<key>-train.png       every frame's shape, packed in rows; its alpha is the cut-out
  app/src/main/assets/scenes/<key>-train.json      where each frame's shape sits in that picture (x, y, w, h)
                                                   and in the video (x, y), or null when nothing is there
  design/scene-lab/generated/<key>-train-check.png  a few frames with the shape in red, to check by eye
"""
import json
import os
import re
import subprocess
import sys

import imageio_ffmpeg
import numpy as np
from PIL import Image, ImageFilter

ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
OUT = os.path.join(ROOT, 'app', 'src', 'main', 'assets', 'scenes')
GEN = os.path.join(ROOT, 'design', 'scene-lab', 'generated')
FF = imageio_ffmpeg.get_ffmpeg_exe()
# Per scene: where the moving thing runs (screen pixels at 1920x1080), and the scenery's cut-out it rides on (the
# search stays on or just above it): City's is drawn by hand; otherwise the scene's own (scene_prep.py, run first).
SCENES = {
    'city': {'crop': (0, 285, 1584, 705), 'mask': os.path.join(ROOT, 'design', 'scene-lab', 'set2', 'city-mask.png')},
    'outpost': {'crop': (240, 420, 1920, 700), 'darker': True},
}
# How soft the cut-out's edge is (video pixels): a little, so the train's edge doesn't step against the digits.
FEATHER = 1.2


def frames_of(loop, crop):
    err = subprocess.run([FF, '-i', loop], capture_output=True, text=True).stderr
    vw, vh = (int(v) for v in re.search(r'Video: .*?, (\d{3,5})x(\d{3,5})', err).groups())
    k = vw / 1920
    x0, y0, x1, y1 = (int(v * k) // 2 * 2 for v in crop)
    raw = subprocess.run([FF, '-v', 'error', '-i', loop, '-vf', f'crop={x1 - x0}:{y1 - y0}:{x0}:{y0}',
                          '-f', 'rawvideo', '-pix_fmt', 'rgb24', '-'], capture_output=True, check=True).stdout
    return np.frombuffer(raw, np.uint8).reshape(-1, y1 - y0, x1 - x0, 3), (x0, y0), k, (vw, vh)


def trace(frames, origin, size, mask_path, darker=False):
    """Where the train is in each frame: it differs from the empty scene (each pixel's median over the loop) and lies
    on or just above the scenery's cut-out. Gaps between its windows are closed and filled, and specks the water or
    lights leave are dropped. With darker, only what is darker than the empty scene counts: Outpost's snowcat on the
    snow, without the light its headlamps throw."""
    from scipy import ndimage
    h, w = frames.shape[1:3]
    mask = Image.open(mask_path)
    mask = mask.getchannel('A') if 'A' in mask.getbands() else mask.convert('L')
    cut = np.asarray(mask.resize(size, Image.LANCZOS), np.uint8)
    cut = cut[origin[1]:origin[1] + h, origin[0]:origin[0] + w] > 127
    reach = int(70 * size[1] / 1080)
    near = ndimage.binary_dilation(cut, structure=np.ones((reach * 2 + 1, 3)), origin=(reach, 0)) | cut
    empty = np.median(frames, axis=0).astype(np.int16)
    for f in frames:
        if darker:
            moving = ((empty - f.astype(np.int16)).mean(2) > 40) & near
        else:
            moving = (np.abs(f.astype(np.int16) - empty).max(2) > 24) & near
        moving = ndimage.binary_closing(moving, structure=np.ones((5, 5)), iterations=2)
        moving = ndimage.binary_fill_holes(moving)
        labels, n = ndimage.label(moving)
        if n:
            sizes = ndimage.sum(moving, labels, range(1, n + 1))
            moving = np.isin(labels, 1 + np.flatnonzero(sizes >= 150))
        yield moving


def pack(key, masks, origin, size):
    """Each frame's shape, feathered and cropped to its bounds, packed in rows into one picture (at most 2048 wide,
    so it fits any TV's graphics); its alpha is the cut-out."""
    shapes = []
    for m in masks:
        if not m.any():
            shapes.append(None)
            continue
        ys, xs = np.nonzero(m)
        pad = 2 + int(np.ceil(FEATHER * 3))
        y0, y1, x0, x1 = max(ys.min() - pad, 0), ys.max() + pad + 1, max(xs.min() - pad, 0), xs.max() + pad + 1
        soft = Image.fromarray((m[y0:y1, x0:x1] * 255).astype(np.uint8)).filter(ImageFilter.GaussianBlur(FEATHER))
        shapes.append((soft, origin[0] + x0, origin[1] + y0))
    width, x, y, row, rects = 2048, 0, 0, 0, []
    for s_ in shapes:
        if s_ is None:
            rects.append(None)
            continue
        w, h = s_[0].size
        if x + w > width:
            x, y, row = 0, y + row + 1, 0
        rects.append([int(v) for v in (x, y, w, h, s_[1], s_[2])])
        x, row = x + w + 1, max(row, h)
    sheet = Image.new('L', (width, y + row + 1), 0)
    for s_, r in zip(shapes, rects):
        if s_ is not None:
            sheet.paste(s_[0], (r[0], r[1]))
    Image.merge('LA', (Image.new('L', sheet.size, 0), sheet)).save(os.path.join(OUT, f'{key}-train.png'), optimize=True)
    info = {'sheet': f'scenes/{key}-train.png', 'fps': 24, 'frames': len(rects), 'video': list(size), 'rects': rects}
    with open(os.path.join(OUT, f'{key}-train.json'), 'w') as f:
        json.dump(info, f, separators=(',', ':'))
    return shapes, sheet.size


def check(key, frames, shapes, origin):
    lit = [i for i in range(len(frames)) if shapes[i]]
    tiles = []
    for i in ([lit[int(q * (len(lit) - 1))] for q in (0.1, 0.35, 0.6, 0.85)] if lit else []):
        im = Image.fromarray(frames[i])
        a, x, y = shapes[i]
        red = Image.new('RGB', a.size, (255, 0, 0))
        im.paste(red, (x - origin[0], y - origin[1]), a.point(lambda v: v * 0.45))
        tiles.append(im.resize((im.width * 2, im.height * 2), Image.LANCZOS))
    if tiles:
        out = Image.new('RGB', (tiles[0].width, sum(t.height for t in tiles)))
        for n, t in enumerate(tiles):
            out.paste(t, (0, n * t.height))
        out.save(os.path.join(GEN, f'{key}-train-check.png'))


def main(key):
    scene = SCENES[key.split('-')[0]]
    frames, origin, k, size = frames_of(os.path.join(OUT, f'{key}.mp4'), scene['crop'])
    mask = scene.get('mask', os.path.join(OUT, f'{key}-mask.png'))
    shapes, sheet = pack(key, list(trace(frames, origin, size, mask, scene.get('darker', False))), origin, size)
    check(key, frames, shapes, origin)
    print(key, f'train in {sum(1 for s in shapes if s)} of {len(frames)} frames, sheet {sheet}')


if __name__ == '__main__':
    for a in sys.argv[1:]:
        main(a)
