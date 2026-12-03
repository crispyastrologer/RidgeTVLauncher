"""
Turns minimal-tv-icons (https://github.com/Mortisshadow/minimal-tv-icons, MIT) into round icons for
Ridge's On colour style: app/src/main/assets/tvicons/<name>.png plus map.txt (package name to icon).

The pack's icons are 16:9 Apple TV tiles: an app's logo on a vertical gradient. Each logo is lifted off its
tile (pixels kept in proportion to how far they are from the tile's gradient), scaled to sit inside a circle,
and put back on the same gradient stretched to the circle, so wide logos (Prime's smile) aren't cut off.

Usage: tools/.venv/Scripts/python -I tools/tv_icons.py <folder of the pack's soft/1280x720 PNGs>
"""
import os
import sys

import numpy as np
from PIL import Image, ImageDraw

SRC = sys.argv[1]
OUT = os.path.join(os.path.dirname(os.path.abspath(__file__)), '..', 'app', 'src', 'main', 'assets', 'tvicons')
PX = 192
FILL = 0.66  # the logo's half-diagonal reaches about this share of the circle

# Pack icon name -> TV (and phone) package names. Only apps whose identity is certain are listed.
PACKAGES = {
    'stremio': ['com.stremio.one'],
    'disney': ['com.disney.disneyplus'],
    'amazon-prime': ['com.amazon.amazonvideo.livingroom', 'com.amazon.avod.thirdpartyclient'],
    'Youtube': ['com.google.android.youtube.tv', 'com.google.android.youtube'],
    'YoutubeKids': ['com.google.android.youtube.tvkids', 'com.google.android.apps.youtube.kids'],
    'YoutubeMusic': ['com.google.android.youtube.tvmusic', 'com.google.android.apps.youtube.music'],
    'bbc-iplayer': ['bbc.iplayer.android'],
    'Netflix': ['com.netflix.ninja', 'com.netflix.mediaclient'],
    'vlc': ['org.videolan.vlc'],
    'settings': ['com.android.tv.settings'],
    'Plex': ['com.plexapp.android'],
    'Jellyfin': ['org.jellyfin.androidtv'],
    'kodi': ['org.xbmc.kodi'],
    'spotify': ['com.spotify.tv.android'],
    'twitch': ['tv.twitch.android.app'],
    'crunchyroll': ['com.crunchyroll.crunchyroid'],
    'hbo-max': ['com.wbd.stream', 'com.hbo.hbonow'],
    'paramount': ['com.cbs.ott'],
    'emby': ['tv.emby.embyatv'],
    'tivimate': ['ar.tvplayer.tv'],
    'moonlight': ['com.limelight'],
    'cloudstream': ['com.lagradost.cloudstream3'],
    'ProtonVPN': ['ch.protonvpn.android'],
    'mullvad-vpn': ['net.mullvad.mullvadvpn'],
    'nord-vpn': ['com.nordvpn.android'],
    'adguard': ['com.adguard.android'],
    'localsend': ['org.localsend.localsend_app'],
}


def round_mask(n):
    m = Image.new('L', (n * 4, n * 4), 0)
    ImageDraw.Draw(m).ellipse((0, 0, n * 4 - 1, n * 4 - 1), fill=255)
    return m.resize((n, n), Image.LANCZOS)


# Logos that look better as a plain circle of the logo's own colour with a white play button, drawn the
# same way so the two buttons match: Stremio (its diamond's purple-to-blue, sampled from the logo) and
# YouTube (its red).
FILL_LOGO = {'stremio': 0.66, 'Youtube': 0.86}
PLAY = 0.30   # the play triangle's height, as a share of the circle


def play_icon(path, fill_logo):
    """A circle filled with the logo's colours (top to bottom) and a white, slightly rounded play triangle."""
    t = np.asarray(Image.open(path).convert('RGB')).astype(np.float32)
    h, w, _ = t.shape
    col = (t[:, :8].mean(axis=1) + t[:, -8:].mean(axis=1)) / 2
    diff = np.sqrt(((t - col[:, None, :]) ** 2).sum(axis=2)) / 441
    ys, xs = np.where(diff > 0.16)
    cy, cx = (ys.min() + ys.max()) / 2, (xs.min() + xs.max()) / 2
    side = fill_logo * min(xs.max() - xs.min(), ys.max() - ys.min())
    # The logo's own colour down its middle, skipping the white play button: a vertical gradient.
    x0, x1 = int(cx - side * .06), int(cx + side * .06)   # the logo's centre line stays inside its shape
    rows = []
    for y in np.linspace(cy - side * .42, cy + side * .42, 16):
        strip = t[int(y), x0:x1]
        strip = strip[strip.min(axis=1) < 200]   # not white
        rows.append(strip.mean(axis=0) if len(strip) else rows[-1] if rows else np.array([0, 0, 0]))
    # A clean two-colour gradient from the logo's top colour to its bottom colour (no banding).
    top, bottom = np.mean(rows[:3], axis=0), np.mean(rows[-3:], axis=0)
    S = PX * 4
    ramp = np.linspace(0, 1, S)[:, None]
    column = (top[None, :] * (1 - ramp) + bottom[None, :] * ramp).astype(np.uint8)
    grad = Image.fromarray(np.repeat(column[:, None, :], S, axis=1), 'RGB')
    d = ImageDraw.Draw(grad)
    hgt = S * PLAY
    wid = hgt * 0.87
    ox = S / 2 + wid * 0.08   # optical centre: nudge right
    pts = [(ox - wid / 2, S / 2 - hgt / 2), (ox + wid / 2, S / 2), (ox - wid / 2, S / 2 + hgt / 2)]
    d.polygon(pts, fill=(255, 255, 255))
    d.line(pts + [pts[0], pts[1]], fill=(255, 255, 255), width=round(S * 0.022), joint='curve')   # rounded corners
    img = grad.resize((PX, PX), Image.LANCZOS).convert('RGBA')
    out = Image.new('RGBA', (PX, PX))
    out.paste(img, (0, 0), round_mask(PX))
    return out


def round_icon(path, fill_logo=None):
    t = np.asarray(Image.open(path).convert('RGB')).astype(np.float32)
    h, w, _ = t.shape
    col = (t[:, :8].mean(axis=1) + t[:, -8:].mean(axis=1)) / 2  # the tile's vertical gradient
    diff = np.sqrt(((t - col[:, None, :]) ** 2).sum(axis=2)) / 441
    alpha = np.clip((diff - 0.04) / 0.12, 0, 1)
    ys, xs = np.where(alpha > 0.5)
    y0, y1, x0, x1 = ys.min(), ys.max(), xs.min(), xs.max()
    cy, cx = (y0 + y1) / 2, (x0 + x1) / 2
    if fill_logo:
        side = fill_logo * min(x1 - x0, y1 - y0)
        box = (round(cx - side / 2), round(cy - side / 2), round(cx + side / 2), round(cy + side / 2))
        square = Image.fromarray(t.astype(np.uint8), 'RGB').crop(box).resize((PX, PX), Image.LANCZOS).convert('RGBA')
        out = Image.new('RGBA', (PX, PX))
        out.paste(square, (0, 0), round_mask(PX))
        return out
    k = (PX * FILL / 2) / max(np.hypot(x1 - x0, y1 - y0) / 2, 1) * 1.25
    k = min(k, PX * 0.78 / max(x1 - x0, y1 - y0))
    logo = Image.fromarray(np.dstack([t, alpha * 255]).astype(np.uint8), 'RGBA').resize((round(w * k), round(h * k)), Image.LANCZOS)
    grad = Image.fromarray(np.repeat(col[:, None, :], 4, axis=1).astype(np.uint8), 'RGB').resize((PX, PX), Image.BILINEAR)
    base = grad.convert('RGBA')
    base.alpha_composite(logo, (round(PX / 2 - cx * k), round(PX / 2 - cy * k)))
    out = Image.new('RGBA', (PX, PX))
    out.paste(base, (0, 0), round_mask(PX))
    return out


def main():
    os.makedirs(OUT, exist_ok=True)
    lines = []
    for name, pkgs in PACKAGES.items():
        src = os.path.join(SRC, name + '.png')
        if not os.path.exists(src):
            print('missing', name)
            continue
        file = name.lower() + '.png'
        icon = play_icon(src, FILL_LOGO[name]) if name in FILL_LOGO else round_icon(src)
        icon.save(os.path.join(OUT, file), optimize=True)
        lines += [f'{p} {file}' for p in pkgs]
    with open(os.path.join(OUT, 'map.txt'), 'w', encoding='utf-8', newline='\n') as f:
        f.write('\n'.join(lines) + '\n')
    size = sum(os.path.getsize(os.path.join(OUT, f)) for f in os.listdir(OUT))
    print(f'{len(PACKAGES)} icons, {len(lines)} packages, {size / 1e3:.0f} KB')


main()
