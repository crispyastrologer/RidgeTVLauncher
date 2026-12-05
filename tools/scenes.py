"""
Generates Ridge's four layered scenes (Mountains, Dunes, Skyline, Sea) as vector data on the 1920 x 1080 grid.

Writes app/src/main/assets/scenes/<id>.json for the app and, with --preview <dir>, an SVG of each scene with
a sample clock for checking the design in a browser.

Each scene: a sky gradient (4 stops), a sun position and halo, then `back` layers (behind the clock) and
`front` layers (in front of it). A layer is {d: SVG path (M, L, C, Z, absolute), top: ARGB, bottom: ARGB,
y0, y1: the gradient's span}; an optional `alpha` fades it. Glints are small rounded bars lit by the sun.

Everything is deterministic (fixed seeds), so re-running gives the same art.
"""
import json
import math
import os
import random
import sys

W, H = 1920, 1080
ROOT = os.path.join(os.path.dirname(os.path.abspath(__file__)), '..')
OUT = os.path.join(ROOT, 'app', 'src', 'main', 'assets', 'scenes')


# ---------------------------------------------------------------- helpers

def f(x):
    return ('%.1f' % x).rstrip('0').rstrip('.')


def noise1d(seed, n=64):
    rnd = random.Random(seed)
    pts = [rnd.uniform(-1, 1) for _ in range(n + 1)]

    def at(t):  # t in 0..1, smooth value noise
        x = t * n
        i = int(math.floor(x)) % n
        u = x - math.floor(x)
        u = u * u * (3 - 2 * u)
        return pts[i] * (1 - u) + pts[i + 1] * u
    return at


def fbm(seed, octaves=5, base=3.0, gain=0.5):
    layers = [noise1d(seed * 31 + o) for o in range(octaves)]

    def at(t):
        a, amp, freq = 0.0, 1.0, base
        for o in range(octaves):
            a += layers[o]((t * freq) % 1.0) * amp
            amp *= gain
            freq *= 2.03
        return a
    return at


def ridge_path(fn, step=6, bottom=H):
    """A filled silhouette under the curve y = fn(x)."""
    pts = [(x, fn(x)) for x in range(0, W + step, step)]
    d = 'M0 %s ' % f(bottom) + ' '.join('L%s %s' % (f(x), f(y)) for x, y in pts) + ' L%d %s Z' % (W, f(bottom))
    return d


def smooth_path(points, bottom=H, close=True):
    """Catmull-Rom through points, as cubic Beziers, closed down to the bottom edge."""
    p = points
    d = 'M%s %s L%s %s' % (f(p[0][0]), f(bottom), f(p[0][0]), f(p[0][1]))
    for i in range(len(p) - 1):
        p0 = p[i - 1] if i > 0 else p[i]
        p1, p2 = p[i], p[i + 1]
        p3 = p[i + 2] if i + 2 < len(p) else p2
        c1 = (p1[0] + (p2[0] - p0[0]) / 6, p1[1] + (p2[1] - p0[1]) / 6)
        c2 = (p2[0] - (p3[0] - p1[0]) / 6, p2[1] - (p3[1] - p1[1]) / 6)
        d += ' C%s %s %s %s %s %s' % (f(c1[0]), f(c1[1]), f(c2[0]), f(c2[1]), f(p2[0]), f(p2[1]))
    if close:
        d += ' L%s %s Z' % (f(p[-1][0]), f(bottom))
    return d


def layer(d, top, bottom, y0, y1, alpha=1.0, clip=False, role=None):
    """
    [clip]: drawn only inside the layer before it (shadow faces stay on their mountain).
    [role]: 'haze' thins out at night; 'lights' (windows) glow at night and are faint by day.
    Other layers darken and cool at night.
    """
    l = {'d': d, 'top': top, 'bottom': bottom, 'y0': y0, 'y1': y1, 'alpha': alpha}
    if clip:
        l['clip'] = True
    if role:
        l['role'] = role
    return l


def rect(x, y, w, h):
    return 'M%s %s L%s %s L%s %s L%s %s Z' % (f(x), f(y), f(x + w), f(y), f(x + w), f(y + h), f(x), f(y + h))


def tri(x, base, w, h):
    return 'M%s %s L%s %s L%s %s Z' % (f(x - w / 2), f(base), f(x), f(base - h), f(x + w / 2), f(base))


# ---------------------------------------------------------------- mountains

def frange(a, b, step):
    x = a
    if step > 0:
        while x <= b:
            yield x
            x += step
    else:
        while x >= b:
            yield x
            x += step


def peaks_fn(peaks, base, detail_seed, detail=8.0, scale=6.0):
    """A range as overlapping cones (centre, height, left slope, right slope) plus fine fractal detail."""
    n = fbm(detail_seed, 5, scale)

    def fn(x):
        h = 0.0
        for c, ph, sl, sr in peaks:
            s = sl if x < c else sr
            h = max(h, ph - abs(x - c) * s)
        return base - h + n(x / W) * detail
    return fn


def faces(fn, peaks, base, side=-1, width=0.55, step=6):
    """Shadow faces: for each peak, the slope on [side] (-1 left, +1 right) of a crease from the summit."""
    out = []
    for c, ph, sl, sr in peaks:
        slope = sl if side < 0 else sr
        reach = ph / slope * width
        x_end = c + side * reach
        top = [(x, fn(x)) for x in frange(c, x_end, side * step)]
        if len(top) < 2:
            continue
        yc = fn(c)
        # The crease falls from the summit, bowing outwards, to the foot of the range.
        # It ends at the foot of the range; the layer fades the shadow out before then, so no edge shows.
        crease = [(c + side * reach * (t ** 1.7) * 0.35, yc + (base + 40 - yc) * t) for t in [i / 8 for i in range(9)]]
        pts = top + [(x_end, base + 40)] + list(reversed(crease))
        out.append('M' + ' L'.join('%s %s' % (f(x), f(y)) for x, y in pts) + ' Z')
    return ' '.join(out)


def mountains():
    # Calm, broad ranges with little fine detail. The clock's digits span about y 222 to 472 and x 430 to
    # 1500: the near range (in front of the clock) rises to about y 400 to 440 there, so its peaks cut
    # across the digits' feet.
    far_p = [(120, 150, .45, .55), (700, 200, .42, .5), (1250, 230, .5, .42), (1800, 170, .45, .5)]
    mid_p = [(-40, 150, .55, .6), (420, 170, .6, .5), (1000, 140, .5, .55), (1560, 190, .5, .58)]
    near_p = [(200, 130, .45, .4), (640, 205, .5, .45), (1060, 165, .42, .48), (1440, 215, .48, .45), (1980, 120, .5, .5)]
    far = peaks_fn(far_p, 520, 11, 2, 4)
    mid = peaks_fn(mid_p, 560, 23, 2.5, 4)
    near = peaks_fn(near_p, 640, 37, 3, 4)
    hills = peaks_fn([(380, 60, .18, .22), (1500, 70, .22, .18)], 820, 51, 2, 3)
    ground_n = fbm(71, 2, 1.2)
    ground = lambda x: 920 + ground_n(x / W) * 10
    back = [
        layer(ridge_path(far), 0xFF6E6B66, 0xFF64615D, 300, 560),
        layer(rect(0, 440, W, 170), 0x00FFFFFF, 0x1AFFFFFF, 440, 610, role='haze'),  # valley haze
        layer(ridge_path(mid), 0xFF505053, 0xFF424346, 380, 620),
    ]
    front = [
        layer(ridge_path(near), 0xFF303135, 0xFF242528, 420, 760),
        layer(faces(near, near_p, 640), 0x40000000, 0x00000000, 420, 680, clip=True),
        layer(rect(0, 660, W, 260), 0x00FFFFFF, 0x10FFFFFF, 660, 800, role='haze'),  # low mist
        layer(ridge_path(hills), 0xFF18181A, 0xFF111112, 720, 960),
        layer(ridge_path(ground), 0xFF0B0B0C, 0xFF060606, 900, 1080),
    ]
    return {
        'id': 'mountains', 'label': 'Mountains',
        'sky': [0xFF16181B, 0xFF34363B, 0xFF847E75, 0xFF57534D],
        'sun': [1720, 270], 'sunR': 44,
        'back': back, 'front': front, 'glints': [],
    }


# ---------------------------------------------------------------- dunes

def dune_range(crests, base, top, bottom, shade, y0, y1, shade_alpha):
    """
    Sculpted dunes. [crests] are (x, height, span): a long gentle windward slope rising from the left to a
    sharp crest, then a steep slip face (in shadow) dropping to the right.
    """
    pts = [(-200, base)]
    shadows = []
    for x, h, span in crests:
        cy = base - h
        pts += [(x - span * 0.55, base - h * 0.35), (x - span * 0.12, cy + h * 0.04), (x, cy),
                (x + span * 0.16, base - h * 0.32), (x + span * 0.45, base + 6)]
        # Slip face: from the crest a crisp curve down and right, meeting the dune's foot.
        shadows.append('M%s %s C%s %s %s %s %s %s L%s %s C%s %s %s %s %s %s Z' % (
            f(x), f(cy),
            f(x - span * 0.02), f(cy + h * 0.45), f(x + span * 0.10), f(base - 4), f(x + span * 0.30), f(base + 8),
            f(x + span * 0.45), f(base + 6),
            f(x + span * 0.28), f(base - h * 0.15), f(x + span * 0.10), f(cy + h * 0.12), f(x), f(cy)))
    pts.append((W + 200, base))
    return [layer(smooth_path(pts), top, bottom, y0, y1), layer(' '.join(shadows), shade, shade, y0, y1, shade_alpha, clip=True)]


def dunes():
    back = []
    back += dune_range([(260, 110, 700), (980, 150, 820), (1700, 120, 700)], 540, 0xFF8C7B68, 0xFF766858, 380, 600, 0xFF4A4036, 0.55)
    back += [layer(rect(0, 470, W, 140), 0x00FFE9C8, 0x1CFFE9C8, 470, 610, role='haze')]
    back += dune_range([(560, 140, 900), (1420, 175, 1000)], 600, 0xFF6A5C4E, 0xFF5A4E42, 420, 680, 0xFF362E27, 0.6)
    front = []
    # In front of the clock: crests at about y 420 to 450 across the digits, so the clock sits behind them.
    front += dune_range([(330, 205, 900), (1180, 220, 1000), (1900, 150, 800)], 650, 0xFF473E35, 0xFF3A322B, 420, 780, 0xFF221D19, 0.65)
    front += dune_range([(520, 120, 1100), (1500, 110, 1000)], 860, 0xFF29241F, 0xFF201C18, 720, 960, 0xFF100E0C, 0.7)
    front += dune_range([(260, 70, 1200), (1250, 90, 1300)], 1000, 0xFF14120F, 0xFF0C0B0A, 900, 1080, 0xFF060505, 0.7)
    return {
        'id': 'dunes', 'label': 'Dunes',
        'sky': [0xFF1D1A17, 0xFF4A4038, 0xFFA58E74, 0xFF6E5E4E],
        'sun': [240, 300], 'sunR': 44,
        'back': back, 'front': front, 'glints': [],
    }


# ---------------------------------------------------------------- skyline

def poly(pts):
    return 'M' + ' L'.join('%s %s' % (f(x), f(y)) for x, y in pts) + ' Z'


def stepped(cx, base, tiers):
    """A tower in setbacks: [tiers] are (width, top) from the bottom up, each narrower and higher."""
    return ' '.join(rect(cx - w / 2, top, w, base - top + 1) for w, top in tiers)


def skyline():
    """
    Manhattan, flat and minimal: One World Trade Center on the left, the Empire State and Chrysler buildings on
    the right (all clear of the clock, which spans x 430 to 1500), a slim tower rising behind the digits, and
    plain blocks in front whose roofs (about y 400 to 455) hide the digits' feet.
    """
    rnd = random.Random(8)

    def blocks(seed, base, hmin, hmax, wmin, wmax, low=None):
        """[low]: (hmin, hmax) for blocks outside the clock's span, so the landmarks stand clear."""
        r = random.Random(seed)
        x, parts, tops = -10, [], []
        while x < W + 10:
            w = r.uniform(wmin, wmax)
            under_clock = x + w > 440 and x < 1490
            lo, hi = (hmin, hmax) if low is None or under_clock else low
            top = base - r.uniform(lo, hi)
            parts.append(rect(x, top, w + 1, H - top))
            tops.append((x, top, w))
            x += w
        return ' '.join(parts), tops

    far, _ = blocks(1, 560, 50, 120, 120, 240)               # low, hazy, far off
    mid, _ = blocks(2, 600, 90, 190, 90, 180)                # midtown, behind the clock
    near, near_tops = blocks(3, 660, 205, 260, 90, 170, low=(60, 140))   # in front of the clock

    # Landmarks, in the mid layer.
    one_wtc = poly([(212, H), (212, 345), (238, 128), (282, 128), (308, 345), (308, H)]) + ' ' + rect(258.5, 42, 3, 90)
    empire = stepped(1650, H, [(150, 380), (112, 320), (80, 262), (52, 214), (30, 178), (12, 140)]) + ' ' + rect(1648.5, 84, 3, 60)
    chrysler = (rect(1800, 300, 64, H - 300) + ' ' +
                poly([(1800, 302), (1806, 262), (1814, 262), (1818, 232), (1826, 232), (1829, 205), (1835, 205),
                      (1837, 186), (1827, 186), (1832, 168), (1832, 168), (1835, 168), (1841, 186), (1842, 186),
                      (1842, 186), (1846, 205), (1849, 205), (1852, 232), (1850, 232), (1858, 262), (1858, 262), (1864, 302)]) + ' ' +
                rect(1830.5, 110, 3, 62))
    slim = rect(1090, 160, 30, H - 160)                       # a pencil-thin tower behind the digits
    landmarks = ' '.join([one_wtc, empire, chrysler, slim])

    def lit(tops, size, pitch, chance, run, bottom):
        """Lit windows on a grid over each block. A lit window often has lit neighbours on its floor (a flat
        with the lights on), so they come in short runs rather than single specks."""
        ww, wh = size
        px, py = pitch
        out = []
        for x, top, w in tops:
            for wy in range(int(top) + 18, bottom, py):
                on = False
                for wx in range(int(x) + 10, int(x + w) - ww - 6, px):
                    on = rnd.random() < (run if on else chance)
                    if on:
                        out.append(rect(wx, wy, ww, wh))
        return out

    _, mid_tops = blocks(2, 600, 90, 190, 90, 180)
    windows = lit(near_tops, (6, 8), (15, 22), 0.07, 0.55, H - 190)
    far_windows = lit(mid_tops, (4, 5), (11, 15), 0.05, 0.45, 700)
    back = [
        layer(far, 0xFF5B5A5D, 0xFF4E4E52, 400, 620),
        layer(rect(0, 460, W, 200), 0x00FFFFFF, 0x12FFFFFF, 460, 660, role='haze'),
        layer(mid + ' ' + landmarks, 0xFF3E3F44, 0xFF2F3034, 60, 700),
        layer(' '.join(far_windows), 0xFFF3E2B8, 0xFFF3E2B8, 300, 700, 0.5, role='lights'),
        # Red beacons on the masts.
        layer(' '.join([rect(258, 42, 4, 4), rect(1648, 84, 4, 4), rect(1830, 110, 4, 4), rect(1103, 158, 4, 4)]),
              0xFFFF5A48, 0xFFFF5A48, 40, 170, 0.9, role='lights'),
        layer(rect(0, 520, W, 160), 0x00C8CCD4, 0x1EC8CCD4, 520, 680, role='haze'),  # haze behind the near blocks
    ]
    front = [
        layer(near, 0xFF222327, 0xFF18191C, 400, 900),
        layer(' '.join(windows), 0xFFF3E2B8, 0xFFF3E2B8, 400, 1080, 0.6, role='lights'),
        layer(rect(0, 760, W, 180), 0x00C8CCD4, 0x14C8CCD4, 760, 940, role='haze'),
        layer(rect(0, 900, W, 180), 0xFF0E0F11, 0xFF060606, 900, 1080),   # the quay
    ]
    return {
        'id': 'skyline', 'label': 'Skyline',
        'sky': [0xFF121419, 0xFF2C2F38, 0xFF6E6A68, 0xFF3A3A3E],
        'sun': [110, 250], 'sunR': 44,
        'back': back, 'front': front, 'glints': [],
    }


# ---------------------------------------------------------------- sea

def sea():
    horizon = 425   # above the digits' feet (about y 472): the clock sets into the sea
    head_n = fbm(13, 5, 1.6)
    def headland(x):  # a cliff on the left falling into the sea
        if x > 760:
            return horizon + 2
        t = x / 760
        return horizon - (1 - t ** 1.6) * 120 - head_n(x / W) * 18 * (1 - t)
    island_n = fbm(19, 4, 3.0)
    def island(x):
        c, w = 1180, 260
        if abs(x - c) > w:
            return horizon + 2
        t = (x - c) / w
        return horizon - (1 - t * t) * 26 - island_n(x / W) * 5
    lighthouse = rect(180, 330, 10, 40) + ' ' + rect(177, 324, 16, 8)
    back = [
        layer(ridge_path(island), 0xFF5A5A5C, 0xFF4E4E50, 430, 480),
        layer(ridge_path(headland) + ' ' + lighthouse, 0xFF3C3D40, 0xFF2C2D30, 320, 480),
        layer(rect(180, 326, 10, 5), 0xFFFFE2A8, 0xFFFFE2A8, 320, 335, 1.0, role='lights'),   # the lamp
    ]
    # Water: lighter at the horizon, darker toward us; wave lines closer together near the horizon.
    lines = []
    rnd = random.Random(4)
    y, gap = horizon + 8, 6.0
    while y < 1000:
        x = rnd.uniform(-200, 0)
        while x < W:
            seg = rnd.uniform(60, 260) * (1 + (y - horizon) / 300)
            if rnd.random() < 0.6:
                lines.append(rect(x, y, seg, 1.2 + (y - horizon) / 260))
            x += seg + rnd.uniform(20, 160)
        y += gap
        gap *= 1.11
    # The sun's path on the water: short bars under the sun, wider and sparser toward us.
    glints = []
    sx = 1680
    y, gap = horizon + 10, 5.0
    while y < 860:
        k = (y - horizon) / 400
        for _ in range(2 if k < 0.4 else 1):
            w = rnd.uniform(30, 110) * (1 - k * 0.5)
            jitter = rnd.uniform(-40, 40) * (0.4 + k)
            glints.append([sx + jitter - w / 2, y, w, 2 + k * 3, max(0.12, 0.75 - k)])
        y += gap
        gap *= 1.16
    rocks = peaks_fn([(-60, 260, .5, .55), (300, 150, .6, .5), (620, 60, .4, .4)], 1000, 61, 5, 5)
    front = [
        layer(rect(0, horizon, W, H - horizon), 0xFF4A4D52, 0xFF1A1C1F, horizon, 1000),
        layer(' '.join(lines), 0xFFFFFFFF, 0xFFFFFFFF, horizon, 1000, 0.07, role='haze'),
        layer(ridge_path(rocks), 0xFF0E0E0F, 0xFF080808, 820, 1080),
    ]
    return {
        'id': 'sea', 'label': 'Sea',
        'sky': [0xFF171A1E, 0xFF353A40, 0xFF8A8780, 0xFF60605D],
        'sun': [1680, 300], 'sunR': 44,
        'back': back, 'front': front, 'glints': glints,
    }


# ---------------------------------------------------------------- output

def argb(c):
    a = ((c >> 24) & 255) / 255
    return 'rgba(%d,%d,%d,%.3f)' % ((c >> 16) & 255, (c >> 8) & 255, c & 255, a)


def svg_preview(s, path, clock='14:21', accent=0xFFFF4D2E):
    out = ['<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 1920 1080" width="1920" height="1080">', '<defs>']
    sk = s['sky']
    out.append('<linearGradient id="sky" x1="0" y1="0" x2="0" y2="1">' + ''.join(
        '<stop offset="%s" stop-color="%s"/>' % (o, argb(c)) for o, c in zip((0, .38, .62, 1), sk)) + '</linearGradient>')
    out.append('<radialGradient id="halo"><stop offset="0" stop-color="%s" stop-opacity=".28"/><stop offset="1" stop-color="%s" stop-opacity="0"/></radialGradient>' % (argb(accent), argb(accent)))
    for i, l in enumerate(s['back'] + s['front']):
        out.append('<linearGradient id="g%d" gradientUnits="userSpaceOnUse" x1="0" y1="%s" x2="0" y2="%s"><stop offset="0" stop-color="%s"/><stop offset="1" stop-color="%s"/></linearGradient>' % (
            i, l['y0'], l['y1'], argb(l['top']), argb(l['bottom'])))
    out.append('</defs><rect width="1920" height="1080" fill="url(#sky)"/>')
    sx, sy = s['sun']
    out.append('<circle cx="%s" cy="%s" r="%s" fill="url(#halo)"/>' % (sx, sy, s['sunR'] * 5))
    out.append('<circle cx="%s" cy="%s" r="%s" fill="%s"/>' % (sx, sy, s['sunR'], argb(accent)))
    i = 0
    prev = [None]
    def emit(l, i):
        clip = ''
        if l.get('clip') and prev[0]:
            out.append('<clipPath id="c%d"><path d="%s"/></clipPath>' % (i, prev[0]))
            clip = ' clip-path="url(#c%d)"' % i
        out.append('<path d="%s" fill="url(#g%d)" opacity="%s"%s/>' % (l['d'], i, l['alpha'], clip))
        if not l.get('clip'):
            prev[0] = l['d']
    for l in s['back']:
        emit(l, i); i += 1
    # The dot clock's area on the TV: x 430 to 1500, y 222 to 472, as rows of squares.
    for y in range(222, 472, 36):
        for x in range(430, 1500, 36):
            out.append('<rect x="%d" y="%d" width="30" height="30" rx="3" fill="#F2F2F0"/>' % (x, y))
    for l in s['front']:
        emit(l, i); i += 1
    for x, y, w, h, a in s['glints']:
        out.append('<rect x="%s" y="%s" width="%s" height="%s" rx="%s" fill="%s" opacity="%s"/>' % (f(x), f(y), f(w), f(h), f(h / 2), argb(accent), f(a)))
    out.append('</svg>')
    open(path, 'w', encoding='utf-8').write(''.join(out))


# Night: each scene's own sky and, for its solid layers from the back forward, a (top, bottom) gradient,
# in moonlit blues (violet for the dunes) with clear steps between the layers. The app fades to these.
NIGHT = {
    'mountains': ([0xFF03050B, 0xFF08101F, 0xFF15233D, 0xFF22324F],
                  [(0xFF33425F, 0xFF27344D), (0xFF1F2A40, 0xFF182235), (0xFF111827, 0xFF0D1320),
                   (0xFF080C15, 0xFF060910), (0xFF040509, 0xFF020306)]),
    'dunes': ([0xFF05050C, 0xFF0F0E21, 0xFF221F3D, 0xFF2E2A4A],
              [(0xFF3E3956, 0xFF332F49), (0xFF2B2740, 0xFF232035), (0xFF1C192B, 0xFF161422),
               (0xFF0F0D18, 0xFF0B0A12), (0xFF060509, 0xFF040306)]),
    'skyline': ([0xFF04060C, 0xFF0B1226, 0xFF1F2442, 0xFF3A3052],
                [(0xFF262C45, 0xFF20263B), (0xFF161B2C, 0xFF121726), (0xFF0B0E18, 0xFF080A12),
                 (0xFF040509, 0xFF020306)]),
    'sea': ([0xFF03050B, 0xFF08101F, 0xFF15233D, 0xFF22324F],
            [(0xFF202C45, 0xFF1B253B), (0xFF121A2B, 0xFF0E1523), (0xFF1A2640, 0xFF05080E),
             (0xFF040509, 0xFF020306)]),
}


def add_night(s):
    sky, colours = NIGHT[s['id']]
    s['nightSky'] = sky
    solid = [l for l in s['back'] + s['front'] if not l.get('clip') and not l.get('role')]
    assert len(solid) == len(colours), (s['id'], len(solid))
    for l, (top, bottom) in zip(solid, colours):
        l['nightTop'], l['nightBottom'] = top, bottom
    return s


def main():
    scenes = [add_night(s) for s in [mountains(), dunes(), skyline(), sea()]]
    os.makedirs(OUT, exist_ok=True)
    for s in scenes:
        with open(os.path.join(OUT, s['id'] + '.json'), 'w', encoding='utf-8', newline='\n') as o:
            json.dump(s, o, separators=(',', ':'))
    if '--preview' in sys.argv:
        d = sys.argv[sys.argv.index('--preview') + 1]
        os.makedirs(d, exist_ok=True)
        for s in scenes:
            svg_preview(s, os.path.join(d, s['id'] + '.svg'))
    print('ok', [(s['id'], os.path.getsize(os.path.join(OUT, s['id'] + '.json')) // 1024) for s in scenes])


main()
