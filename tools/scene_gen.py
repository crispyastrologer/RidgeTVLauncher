"""
Generates Ridge's scene illustrations with Google's Gemini API. Each call costs credit on the key's project.
Once the four times of day of a scene look right, tools/scene_prep.py puts them in the app.

The API key comes from GEMINI_API_KEY or `geminiKey=` in the git-ignored keystore.properties
(make one at aistudio.google.com, API keys). Images go to design/scene-lab/generated/.

    python tools/scene_gen.py --models                    list the image models your key can use
    python tools/scene_gen.py mountains                   1 take of Mountains in its colours
    python tools/scene_gen.py mountains -n 5              5 takes
    python tools/scene_gen.py mountains --from mountains-ref-2.png
                                                          dawn, day, sunset and night from the take you chose
    python tools/scene_gen.py all                         1 take of every scene

Each image's prompt is saved next to it (.txt), so a good one can be repeated or tweaked.
"""
import argparse
import base64
import json
import os
import sys
import time
import urllib.error
import urllib.request

ROOT = os.path.join(os.path.dirname(os.path.abspath(__file__)), '..')
OUT = os.path.join(ROOT, 'design', 'scene-lab', 'generated')
API = 'https://generativelanguage.googleapis.com/v1beta/'
DEFAULT_MODEL = 'gemini-3-pro-image'

STYLE = ('Minimal flat vector illustration, smooth soft shapes with clean edges, no outlines, no fine texture. '
         'Limited harmonious palette, soft gradients, gentle atmospheric haze where layers recede, a very subtle film grain. '
         'Calm, quiet, lots of negative space. Widescreen 16:9 landscape composition for a TV screen. '
         'No text, no letters, no logos, no signature, no watermark, no border, no frame.')

LAYOUT = ('Composition: the upper half is open, empty sky with nothing in it except a soft sun or moon placed well off-centre, '
          'in the outer right or left quarter, never in the middle. The main skyline of the landscape crosses the image at about 40 to 45 percent of '
          'its height. The bottom quarter is simple and darker, with little detail. Any small focal detail sits in the '
          'left or right third, a little below the skyline, never in the centre.')

SCENES = {
    'mountains': ('Two or three soft mountain ranges fading into haze, the far ones pale, the near ones deeper in tone, '
                  'standing behind a perfectly calm lake. Low mist lies on the water at the foot of the mountains. The '
                  'mountains are softly mirrored in the lake. A tiny rowing boat with one person sits on the water in the '
                  'right third.'),
    'dunes': ('Smooth, sculpted sand dunes with long curved crests and soft shadowed slip faces, overlapping in two or '
              'three bands that fade into haze toward the horizon. A big open sky. A low sun in the left third. Fine wind '
              'ripples on the nearest dune only.'),
    'sea': ('A tall pale chalk cliff with a natural arch on the left side, a smooth beach curving away from it, and a '
            'calm sea stretching to a flat horizon. A low sun in the right third lays a soft shimmering column of light '
            'across the water. Thin wisps of cloud near the horizon.'),
    'skyline': ('A quiet city street at blue hour in thick soft haze. Tall simple building blocks fade into the haze in '
                'the distance, their tops lost in fog. On the far left, one dark building wall rises out of frame. At its '
                'foot, a small shop with a glowing warm orange doorway and two tiny silhouetted people in it. A single '
                'street lamp with a soft halo beside it. Far down the street on the right, the small glowing headlights of '
                'a taxi. Mostly shades of blue, with the doorway and lamps the only warm light.'),
}

# Each scene's own colours, picked from reference art that isn't in the repo: the first takes use these, and the
# other times of day are made from the chosen take.
PALETTES = {
    'mountains': ('Colours (like a soft coral dawn): the sky is a smooth gradient from warm coral red (#FE696B) at the '
                  'top through salmon (#FC938F) to pale peach (#FEB6A8) at the horizon. The far mountains are hazy '
                  'lavender grey (#9B97B0), the nearer ones muted slate blue (#445C80 to #59779D), fading into pale '
                  'lilac mist (#AFABBC) at their feet. The lake reflects the peach sky near the shore and deepens to '
                  'dark navy (#314E70 to #041D3B) at the bottom. No teal, no green, no yellow.'),
    'dunes': ('Colours (like a warm amber dusk): the sky is a smooth gradient from burnt sienna (#AF6C4F) at the top '
              'through caramel (#C29367) to pale golden sand (#DDBF89) at the horizon. The far dunes are soft rust '
              'and terracotta, the nearest ones deep plum brown and charcoal (#583B40, #26272C). No blue, no green.'),
    'sea': ('Colours (like a clear evening on the coast): the sky is a smooth gradient from deep cobalt blue (#143F83) '
            'at the top through periwinkle (#888CAF) to warm peach (#F6AD8A) at the horizon. The sun is pale '
            'golden. The cliff is pale cream lit warm on its sunny side and lavender in shadow. The sea is soft '
            'periwinkle with the golden sun column. The beach is dusky rose sand, the foreground deep indigo (#1A2344).'),
    'skyline': ('Colours: mostly blues, from deep navy (#0C2B52) in the closest wall through cobalt to a bright hazy '
                'sky blue (#3F92D6) in the distant fog. The only warm colours are the glowing orange doorway and the '
                'soft yellow lamps.'),
}

TIMES = {
    'dawn': 'At dawn: a soft pink and peach sky, pale light, the sun just above the horizon, cool shadows.',
    'day': 'In soft daylight: a clear pale sky, gentle even light, the sun high and small.',
    'sunset': 'At sunset: a warm amber and coral sky, long soft light, the sun low and glowing.',
    'night': 'At night: a deep blue sky with a few faint stars and a small bright moon, cool moonlight, any windows or lamps glowing warm.',
}

VARIANT = ('Use this image. Keep exactly the same scene, composition, shapes, framing and style. '
           'Keep the middle of the sky empty: put the sun or moon near the far right edge of the image, low, just above '
           'the mountains, not behind the centre. Change only the time of day and its light and colours: ')


def api_key():
    k = os.environ.get('GEMINI_API_KEY')
    if k:
        return k.strip()
    try:
        for line in open(os.path.join(ROOT, 'keystore.properties'), encoding='utf-8'):
            if line.strip().startswith('geminiKey='):
                return line.split('=', 1)[1].strip()
    except FileNotFoundError:
        pass
    sys.exit('No Gemini API key: add a line geminiKey=... to keystore.properties (git-ignored), '
             'or set GEMINI_API_KEY. Make a key at aistudio.google.com > Get API key.')


def call(path, body=None, key=None, method=None):
    req = urllib.request.Request(API + path, data=json.dumps(body).encode() if body is not None else None,
                                 method=method or ('POST' if body is not None else 'GET'),
                                 headers={'Content-Type': 'application/json', 'x-goog-api-key': key})
    try:
        with urllib.request.urlopen(req, timeout=180) as r:
            return json.load(r)
    except urllib.error.HTTPError as e:
        msg = e.read().decode('utf-8', 'replace')
        try:
            msg = json.loads(msg)['error']['message']
        except Exception:
            pass
        raise RuntimeError('%s: %s' % (e.code, msg))


def list_models(key):
    names, page = [], ''
    while True:
        r = call('models?pageSize=200' + ('&pageToken=' + page if page else ''), key=key)
        for m in r.get('models', []):
            n = m['name'].split('/', 1)[1]
            if 'image' in n or n.startswith('imagen'):
                names.append((n, ', '.join(m.get('supportedGenerationMethods', []))))
        page = r.get('nextPageToken')
        if not page:
            return names


def generate(key, model, prompt, image=None, size='2K'):
    """One image from Gemini (generateContent), optionally from a starting image. Returns PNG/JPEG bytes."""
    parts = []
    if image:
        mime = 'image/png' if image.lower().endswith('.png') else 'image/jpeg'
        parts.append({'inline_data': {'mime_type': mime, 'data': base64.b64encode(open(image, 'rb').read()).decode()}})
    parts.append({'text': prompt})
    body = {'contents': [{'parts': parts}],
            'generationConfig': {'responseModalities': ['IMAGE'], 'imageConfig': {'aspectRatio': '16:9'}}}
    if size:  # 1K, 2K or 4K: only some models take it
        body['generationConfig']['imageConfig']['imageSize'] = size
    for attempt in range(3):
        try:
            r = call('models/%s:generateContent' % model, body, key)
            for c in r.get('candidates', []):
                for p in c.get('content', {}).get('parts', []):
                    d = p.get('inlineData') or p.get('inline_data')
                    if d:
                        return base64.b64decode(d['data']), d.get('mimeType', 'image/png')
            reason = (r.get('candidates') or [{}])[0].get('finishReason') or r.get('promptFeedback')
            raise RuntimeError('no image returned (%s)' % reason)
        except RuntimeError as e:
            if 'free_tier' in str(e) and 'limit: 0' in str(e):
                raise RuntimeError('this key is on the free tier, which has no image generation for %s. Turn on billing '
                                   'for the project of this key in AI Studio (aistudio.google.com > Billing), then run this again.' % model)
            if attempt == 2 or not any(s in str(e) for s in ('429', '500', '503', 'no image')):
                raise
            print('  retrying after:', e)
            time.sleep(8 * (attempt + 1))


def save(data, mime, name, prompt):
    ext = '.png' if 'png' in mime else '.jpg'
    path = os.path.join(OUT, name + ext)
    open(path, 'wb').write(data)
    open(os.path.join(OUT, name + '.txt'), 'w', encoding='utf-8').write(prompt + '\n')
    print('  saved', os.path.relpath(path, ROOT))


def next_free(prefix):
    i = 1
    while any(os.path.exists(os.path.join(OUT, '%s-%d%s' % (prefix, i, e))) for e in ('.png', '.jpg')):
        i += 1
    return i


def main():
    ap = argparse.ArgumentParser(description='Generate Ridge scene illustrations with Gemini.')
    ap.add_argument('scene', nargs='?', choices=list(SCENES) + ['all'])
    ap.add_argument('-n', type=int, default=1, help='takes per scene (default 1: each costs credit)')
    ap.add_argument('--from', dest='src', help='a chosen day image in generated/: make the other times of day from it')
    ap.add_argument('--times', default='dawn,day,sunset,night', help='with --from: which times (default dawn,sunset,night)')
    ap.add_argument('--note', default='', help='with --from: an extra instruction for every variant')
    ap.add_argument('--model', default=DEFAULT_MODEL)
    ap.add_argument('--size', default='2K', help='1K, 2K or 4K (models that support it); "" for the default')
    ap.add_argument('--models', action='store_true', help='list the image models this key can use')
    ap.add_argument('--dry', action='store_true', help='print the prompts without calling the API')
    a = ap.parse_args()
    os.makedirs(OUT, exist_ok=True)

    if a.models:
        for n, methods in list_models(api_key()):
            print('%-45s %s' % (n, methods))
        return
    if not a.scene:
        ap.error('name a scene, or use --models')
    key = None if a.dry else api_key()

    scenes = list(SCENES) if a.scene == 'all' else [a.scene]
    for s in scenes:
        if a.src:
            src = a.src if os.path.isabs(a.src) else os.path.join(OUT, a.src)
            if not os.path.exists(src):
                sys.exit('Not found: ' + src)
            base = os.path.splitext(os.path.basename(src))[0]
            for t in [t.strip() for t in a.times.split(',') if t.strip()]:
                prompt = VARIANT + TIMES[t] + (' ' + a.note if a.note else '')
                print('%s, %s, from %s' % (s, t, base))
                if a.dry:
                    print('  ' + prompt)
                    continue
                data, mime = generate(key, a.model, prompt, src, a.size)
                save(data, mime, '%s-%s-from-%s' % (s, t, base.replace(s + '-', '')), prompt)
        else:
            prompt = ' '.join([SCENES[s], PALETTES[s], STYLE, LAYOUT])
            start = next_free('%s-ref' % s)
            for i in range(start, start + a.n):
                print('%s, take %d' % (s, i))
                if a.dry:
                    print('  ' + prompt)
                    break
                data, mime = generate(key, a.model, prompt, size=a.size)
                save(data, mime, '%s-ref-%d' % (s, i), prompt)
    if not a.dry:
        print('Saved in', os.path.normpath(OUT))


if __name__ == '__main__':
    try:
        main()
    except RuntimeError as e:
        sys.exit('Gemini: %s' % e)
