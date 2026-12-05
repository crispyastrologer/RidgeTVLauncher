"""
Renders home-screen pictures for the README from Ridge's own assets, laid out as the app lays them out:
the wallpaper (a drawn scene or a photo with its scrim), the dot-matrix clock (Doto) at the scene's or photo's
own position, the scenery in front of the clock (scene front layers, or the photo again through its mask),
the dot grid, the header, the gear, a dock (minimal-tv-icons) and the hint under it.

Usage: tools/.venv/Scripts/python -I tools/readme_shots.py
Writes design/screens/readme-*.jpg. Needs Microsoft Edge (headless) to render.

Since 1.3.0 the README uses real screenshots from the RidgeTV emulator instead (Lisbon, one profile,
the emulator's own apps on the dock); this renderer predates the centred weather and the glass dock.
"""
import base64
import io
import json
import os
import subprocess
import tempfile

from PIL import Image

ROOT = os.path.join(os.path.dirname(os.path.abspath(__file__)), '..')
ASSETS = os.path.join(ROOT, 'app', 'src', 'main', 'assets')
FONTS = os.path.join(ROOT, 'app', 'src', 'main', 'res', 'font')
OUT = os.path.join(ROOT, 'design', 'screens')
EDGE = r'C:\Program Files (x86)\Microsoft\Edge\Application\msedge.exe'
ACCENT = '#FF3B1F'
DOCK = ['stremio', 'disney', 'amazon-prime', 'youtube', 'bbc-iplayer', 'netflix', 'spotify']
LABEL = 'Stremio'

SHOTS = [
    # (output name, kind, id, clock text, date, weather line)
    ('readme-photo-sunset', 'photo', 'sunset-clear-2', '18:52', 'SAT 6 DEC', '16° CLEAR · H 18° L 11°'),
    ('readme-photo-dawn', 'photo', 'dawn-clear-2', '07:12', 'SUN 7 DEC', '11° CLEAR · H 19° L 10°'),
    ('readme-photo-night', 'photo', 'night-clear-1', '22:10', 'FRI 5 DEC', '12° CLEAR · H 17° L 10°'),
    ('readme-scene-mountains', 'scene', 'mountains', '07:45', 'MON 8 DEC', '9° MOSTLY CLEAR · H 14° L 6°'),
    ('readme-scene-sea', 'scene', 'sea', '17:30', 'TUE 9 DEC', '15° CLEAR · H 17° L 10°'),
    ('readme-scene-dunes', 'scene', 'dunes', '16:05', 'WED 10 DEC', '21° SUNNY · H 23° L 13°'),
    ('readme-scene-skyline', 'scene', 'skyline', '20:40', 'THU 11 DEC', '13° CLEAR · H 16° L 9°'),
]


def data_uri(path_or_bytes, mime):
    data = path_or_bytes if isinstance(path_or_bytes, bytes) else open(path_or_bytes, 'rb').read()
    return f'data:{mime};base64,' + base64.b64encode(data).decode()


def argb(c):
    return 'rgba(%d,%d,%d,%.3f)' % ((c >> 16) & 255, (c >> 8) & 255, c & 255, ((c >> 24) & 255) / 255)


def scene_svgs(scene_id):
    s = json.load(open(os.path.join(ASSETS, 'scenes', scene_id + '.json')))

    def layers(group, start):
        defs, body, prev = [], [], None
        for i, l in enumerate(s[group]):
            gid = f'g{start + i}'
            defs.append(f'<linearGradient id="{gid}" gradientUnits="userSpaceOnUse" x1="0" y1="{l["y0"]}" x2="0" y2="{l["y1"]}">'
                        f'<stop offset="0" stop-color="{argb(l["top"])}"/><stop offset="1" stop-color="{argb(l["bottom"])}"/></linearGradient>')
            clip = ''
            if l.get('clip') and prev:
                defs.append(f'<clipPath id="c{gid}"><path d="{prev}"/></clipPath>')
                clip = f' clip-path="url(#c{gid})"'
            body.append(f'<path d="{l["d"]}" fill="url(#{gid})" opacity="{l.get("alpha", 1)}"{clip}/>')
            if not l.get('clip') and not l.get('role'):
                prev = l['d']
        return defs, body

    sk = s['sky']
    sx, sy = s['sun']
    r = s.get('sunR', 44)
    bdefs, bbody = layers('back', 0)
    back = ('<svg viewBox="0 0 1920 1080" xmlns="http://www.w3.org/2000/svg"><defs>'
            '<linearGradient id="sky" x1="0" y1="0" x2="0" y2="1">'
            + ''.join(f'<stop offset="{o}" stop-color="{argb(c)}"/>' for o, c in zip((0, .38, .62, 1), sk)) +
            f'</linearGradient><radialGradient id="halo"><stop offset="0" stop-color="{ACCENT}" stop-opacity=".26"/>'
            f'<stop offset="1" stop-color="{ACCENT}" stop-opacity="0"/></radialGradient>' + ''.join(bdefs) +
            f'</defs><rect width="1920" height="1080" fill="url(#sky)"/><circle cx="{sx}" cy="{sy}" r="{r * 5}" fill="url(#halo)"/>'
            f'<circle cx="{sx}" cy="{sy}" r="{r}" fill="{ACCENT}"/>' + ''.join(bbody) + '</svg>')
    fdefs, fbody = layers('front', 100)
    glints = ''.join(f'<rect x="{x:.1f}" y="{y:.1f}" width="{w:.1f}" height="{h:.1f}" rx="{h / 2:.1f}" fill="{ACCENT}" opacity="{a:.2f}"/>'
                     for x, y, w, h, a in s['glints'])
    front = ('<svg viewBox="0 0 1920 1080" xmlns="http://www.w3.org/2000/svg"><defs>' + ''.join(fdefs) + '</defs>'
             + ''.join(fbody) + glints + '</svg>')
    return back, front


def photo_layers(key):
    img = Image.open(os.path.join(ASSETS, 'photos', key + '.jpg')).convert('RGB')
    # Centre crop to 16:9, as the app does (ContentScale.Crop).
    w, h = img.size
    tw, th = (w, round(w * 9 / 16)) if w / h < 16 / 9 else (round(h * 16 / 9), h)
    img = img.crop(((w - tw) // 2, (h - th) // 2, (w - tw) // 2 + tw, (h - th) // 2 + th)).resize((1920, 1080), Image.LANCZOS)
    buf = io.BytesIO(); img.save(buf, 'JPEG', quality=90)
    photo = data_uri(buf.getvalue(), 'image/jpeg')
    place = json.load(open(os.path.join(ASSETS, 'photo-clock.json'))).get(key, {})
    mask = None
    if place.get('mask'):
        m = Image.open(os.path.join(ASSETS, 'photo-masks', key + '.png')).convert('LA').resize((1920, 1080), Image.LANCZOS)
        rgba = Image.new('RGBA', m.size, (0, 0, 0, 0)); rgba.putalpha(m.getchannel('A'))
        mb = io.BytesIO(); rgba.save(mb, 'PNG')
        mask = data_uri(mb.getvalue(), 'image/png')
    return photo, mask, place.get('clockTop', 130), place.get('clockSize', 360)


def page(kind, sid, clock, date, weather):
    scrim = 'linear-gradient(180deg,rgba(0,0,0,.6) 0%,rgba(0,0,0,.15) 35%,rgba(0,0,0,.15) 60%,rgba(0,0,0,.75) 100%)'
    if kind == 'scene':
        back, front = scene_svgs(sid)
        top, size = 130, 360
        under = f'<div class="fill">{back}</div>'
        over = f'<div class="fill">{front}</div>'
    else:
        photo, mask, top, size = photo_layers(sid)
        under = f'<div class="fill" style="background:{scrim},url({photo}) center/cover"></div>'
        over = (f'<div class="fill" style="background:{scrim},url({photo}) center/cover;-webkit-mask-image:url({mask});'
                f'mask-image:url({mask});-webkit-mask-size:100% 100%;mask-size:100% 100%"></div>') if mask else ''
    icons = ''.join(
        f'<div class="app{" f" if i == 0 else ""}"><img src="{data_uri(os.path.join(ASSETS, "tvicons", n + ".png"), "image/png")}"></div>'
        for i, n in enumerate(DOCK))
    font = lambda f: data_uri(os.path.join(FONTS, f), 'font/ttf')
    return f'''<!doctype html><html><head><meta charset="utf-8"><style>
@font-face{{font-family:Doto;src:url({font("doto.ttf")});font-weight:100 900}}
@font-face{{font-family:Mono;src:url({font("space_mono_regular.ttf")})}}
body{{margin:0;background:#000}}
#s{{width:1920px;height:1080px;position:relative;overflow:hidden;background:#0A0A0A}}
.fill{{position:absolute;inset:0}} .fill svg{{width:100%;height:100%;display:block}}
.clock{{position:absolute;left:0;right:0;top:{top - 5 * size / 360}px;text-align:center;font:900 {size}px/{size}px Doto;
  font-variation-settings:'wght' 900;color:#F2F2F0;text-shadow:0 2px 16px rgba(0,0,0,.22)}}
.dots{{position:absolute;inset:0;background-image:radial-gradient(circle,rgba(255,255,255,.07) 1.2px,transparent 1.4px);background-size:22px 22px;background-position:11px 11px}}
.head{{position:absolute;left:96px;top:66px;font:22px Mono;letter-spacing:2px;color:#F2F2F0;text-transform:uppercase;line-height:44px}}
.head .w{{font-size:20px;color:rgba(242,242,240,.72)}} .head i{{display:inline-block;width:10px;height:10px;border-radius:5px;background:{ACCENT};margin-right:16px;vertical-align:2px}}
.gear{{position:absolute;right:96px;top:66px;width:64px;height:64px;border-radius:32px;background:rgba(20,20,21,.72);border:1px solid rgba(255,255,255,.22);display:flex;align-items:center;justify-content:center}}
.dock{{position:absolute;left:0;right:0;top:836px;display:flex;justify-content:center;gap:40px}}
.app{{width:112px;height:112px;border-radius:56px;overflow:hidden;border:1px solid rgba(255,255,255,.22);position:relative}}
.app img{{width:100%;height:100%;display:block}}
.app.f{{transform:scale(1.14);box-shadow:0 0 0 6px {ACCENT}e6}}
.label{{position:absolute;top:1000px;left:0;right:0;text-align:center}}
.lab{{position:absolute;top:978px;font:15px Mono;letter-spacing:2px;color:#F2F2F0;text-transform:uppercase}}
.hint{{position:absolute;left:0;right:0;top:1004px;display:flex;justify-content:center}}
.hint div{{font:17px Mono;letter-spacing:2px;color:#B9B7B1;text-transform:uppercase;padding:12px 22px;border-radius:24px;border:1px solid rgba(255,255,255,.16);background:rgba(10,10,10,.35)}}
.hint b{{color:{ACCENT};font-weight:400;margin-right:12px}}
</style></head><body><div id="s">
{under}<div class="clock">{clock}</div>{over}<div class="dots"></div>
<div class="head">{date}<br><i></i>LISBON, PORTUGAL<br><span class="w">{weather}</span></div>
<div class="gear"><svg width="28" height="28" viewBox="0 0 24 24" fill="none" stroke="#F2F2F0" stroke-width="1.6"><circle cx="12" cy="12" r="3.2"/><path d="M19.4 15a1.7 1.7 0 0 0 .3 1.8l.1.1a2 2 0 1 1-2.8 2.8l-.1-.1a1.7 1.7 0 0 0-1.8-.3 1.7 1.7 0 0 0-1 1.5V21a2 2 0 1 1-4 0v-.1a1.7 1.7 0 0 0-1.1-1.5 1.7 1.7 0 0 0-1.8.3l-.1.1a2 2 0 1 1-2.8-2.8l.1-.1a1.7 1.7 0 0 0 .3-1.8 1.7 1.7 0 0 0-1.5-1H3a2 2 0 1 1 0-4h.1a1.7 1.7 0 0 0 1.5-1.1 1.7 1.7 0 0 0-.3-1.8l-.1-.1a2 2 0 1 1 2.8-2.8l.1.1a1.7 1.7 0 0 0 1.8.3H9a1.7 1.7 0 0 0 1-1.5V3a2 2 0 1 1 4 0v.1a1.7 1.7 0 0 0 1 1.5 1.7 1.7 0 0 0 1.8-.3l.1-.1a2 2 0 1 1 2.8 2.8l-.1.1a1.7 1.7 0 0 0-.3 1.8V9a1.7 1.7 0 0 0 1.5 1H21a2 2 0 1 1 0 4h-.1a1.7 1.7 0 0 0-1.5 1z"/></svg></div>
<div class="dock">{icons}</div>
<div class="lab" style="left:{960 - 3 * 152 - 64}px;width:128px;text-align:center">{LABEL}</div>
<div class="hint"><div><b>&#8964;</b>Keep watching · {LABEL}</div></div>
</div></body></html>'''


def main():
    tmp = tempfile.mkdtemp(prefix='ridge-shots-')
    for name, kind, sid, clock, date, weather in SHOTS:
        html = os.path.join(tmp, name + '.html')
        png = os.path.join(tmp, name + '.png')
        open(html, 'w', encoding='utf-8').write(page(kind, sid, clock, date, weather))
        subprocess.run([EDGE, '--headless=new', '--disable-gpu', '--hide-scrollbars', '--window-size=1920,1080',
                        '--virtual-time-budget=5000', f'--screenshot={png}', 'file:///' + html.replace(os.sep, '/')],
                       check=True, capture_output=True)
        Image.open(png).convert('RGB').save(os.path.join(OUT, name + '.jpg'), 'JPEG', quality=86, optimize=True)
        print(name, 'ok')

    # A 2 x 2 grid of the scenes.
    shot = lambda n: Image.open(os.path.join(OUT, n + '.jpg'))
    grid = Image.new('RGB', (1920, 1080))
    for i, n in enumerate(['readme-scene-mountains', 'readme-scene-dunes', 'readme-scene-skyline', 'readme-scene-sea']):
        grid.paste(shot(n).resize((960, 540), Image.LANCZOS), ((i % 2) * 960, (i // 2) * 540))
    grid.save(os.path.join(OUT, 'readme-scenes.jpg'), 'JPEG', quality=86, optimize=True)
    print('grid ok')


main()
