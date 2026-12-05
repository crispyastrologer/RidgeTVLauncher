"""
Builds a page for curating the Photos wallpaper: build/photo-picker.html. Serve the repo folder and open it,
for example: python -m http.server 8765, then http://localhost:8765/build/photo-picker.html

It shows every bundled photo by time of day and weather, with a count per pairing against a target, so the
set can be evened out. Click a photo to keep or drop it, move it to another pairing, and ask for more photos
where a pairing is short. Choices are kept in the browser; "Copy for Claude" gives a summary to paste into a
Claude Code session, which then deletes, renames and searches for new photos.

    python tools/photo_picker.py
"""
import json
import os

ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
ASSETS = os.path.join(ROOT, 'app', 'src', 'main', 'assets')
OUT = os.path.join(ROOT, 'build', 'photo-picker.html')

SLOTS = ['dawn', 'day', 'sunset', 'night']
# Photos renamed when fog joined cloudy and dust joined haze (the same list as Photos.RENAMED in the app).
RENAMED = {
    'dawn-dust-1': 'dawn-haze-4', 'dawn-fog-1': 'dawn-cloudy-4', 'dawn-fog-2': 'dawn-cloudy-5', 'dawn-fog-3': 'dawn-cloudy-6',
    'day-dust-1': 'day-haze-4', 'day-dust-3': 'day-haze-5', 'day-dust-4': 'day-haze-6', 'day-fog-3': 'day-cloudy-6',
}
WEATHER = ['clear', 'cloudy', 'haze', 'rain']

credits = json.load(open(os.path.join(ASSETS, 'photo-credits.json'), encoding='utf-8'))
photos = []
for name in sorted(os.listdir(os.path.join(ASSETS, 'photos'))):
    if not name.endswith('.jpg'):
        continue
    key = name[:-4]
    slot, weather = key.split('-')[:2]
    c = credits.get(key, {})
    photos.append({'key': key, 'slot': slot, 'weather': weather, 'title': c.get('title', key),
                   'author': c.get('author', ''), 'src': '../app/src/main/assets/photos/' + name})

PAGE = r'''<!doctype html>
<html lang="en"><head><meta charset="utf-8"><title>Ridge photo picker</title>
<style>
@font-face { font-family: Mono; src: url(../app/src/main/res/font/space_mono_regular.ttf); }
@font-face { font-family: MonoBold; src: url(../app/src/main/res/font/space_mono_bold.ttf); }
:root { --bg: #0b0b0c; --card: #161617; --line: #2a2a2c; --paper: #f2f2f0; --grey: #9a9a98; --accent: #ff9f0a; --drop: #ff453a; }
* { box-sizing: border-box; }
body { margin: 0; background: var(--bg); color: var(--paper); font: 14px/1.5 Mono, ui-monospace, monospace; letter-spacing: .02em; }
header { position: sticky; top: 0; z-index: 5; background: rgba(11,11,12,.94); backdrop-filter: blur(8px); border-bottom: 1px solid var(--line); padding: 16px 28px; }
h1 { font: 18px MonoBold, monospace; letter-spacing: .12em; text-transform: uppercase; margin: 0 0 4px; }
h1 i { display: inline-block; width: 9px; height: 9px; border-radius: 50%; background: var(--accent); margin-right: 12px; vertical-align: 2px; }
.sub { color: var(--grey); font-size: 12px; }
main { padding: 20px 28px 80px; }
table { border-collapse: collapse; margin: 8px 0 4px; }
th, td { border: 1px solid var(--line); padding: 6px 10px; text-align: center; font-size: 12px; }
th { color: var(--grey); font-weight: normal; text-transform: uppercase; letter-spacing: .1em; }
td .n { font: 15px MonoBold, monospace; }
td.short .n { color: var(--accent); }
td.none .n { color: var(--drop); }
td .want { display: flex; gap: 4px; align-items: center; justify-content: center; margin-top: 4px; color: var(--grey); }
button { font: inherit; color: var(--paper); background: var(--card); border: 1px solid var(--line); border-radius: 999px; padding: 3px 10px; cursor: pointer; }
button:hover { border-color: var(--accent); }
.mini { padding: 0 7px; border-radius: 6px; }
.controls { display: flex; gap: 16px; align-items: center; flex-wrap: wrap; margin-top: 10px; }
input[type=number] { width: 52px; background: var(--card); color: var(--paper); border: 1px solid var(--line); border-radius: 6px; font: inherit; padding: 2px 6px; }
h2 { font: 15px MonoBold, monospace; letter-spacing: .14em; text-transform: uppercase; margin: 36px 0 6px; }
h3 { font-size: 12px; color: var(--grey); letter-spacing: .12em; text-transform: uppercase; margin: 18px 0 8px; font-weight: normal; }
.grid { display: grid; grid-template-columns: repeat(auto-fill, minmax(250px, 1fr)); gap: 14px; }
.card { background: var(--card); border: 1px solid var(--line); border-radius: 12px; overflow: hidden; }
.card img { display: block; width: 100%; aspect-ratio: 16 / 9; object-fit: cover; cursor: pointer; }
.card.drop { border-color: var(--drop); }
.card.drop img { opacity: .25; }
.card.moved { border-color: var(--accent); }
.meta { padding: 8px 10px; font-size: 11px; color: var(--grey); display: grid; gap: 6px; }
.meta b { color: var(--paper); font-weight: normal; }
.row { display: flex; gap: 8px; align-items: center; justify-content: space-between; }
select { background: var(--bg); color: var(--paper); border: 1px solid var(--line); border-radius: 6px; font: inherit; font-size: 11px; padding: 2px 4px; }
.tag { font-size: 10px; letter-spacing: .12em; padding: 1px 7px; border-radius: 6px; }
.tag.keep { background: #1e2a1e; color: #8fd18f; }
.tag.drop { background: #3a1a18; color: #ff8a80; }
textarea { width: 100%; height: 190px; background: var(--card); color: var(--paper); border: 1px solid var(--line); border-radius: 10px; font: 12px Mono, monospace; padding: 12px; }
.lightbox { position: fixed; inset: 0; background: rgba(0,0,0,.92); display: none; align-items: center; justify-content: center; z-index: 9; cursor: zoom-out; }
.lightbox img { max-width: 94vw; max-height: 90vh; }
</style></head><body>
<header>
  <h1><i></i>Ridge photo picker</h1>
  <div class="sub">Click a photo to keep or drop it. "View" shows it large. Move a photo if its time or weather is wrong. Set how many new photos you want where a pairing is short, then copy the summary into Claude.</div>
  <div class="controls">
    <span>Target per pairing <input type="number" id="target" min="0" max="12" value="3"></span>
    <button id="fill">Ask for photos up to the target</button>
    <span id="totals" class="sub"></span>
  </div>
</header>
<main>
  <table id="matrix"></table>
  <div class="sub">Counts are photos kept in each pairing. Orange: under the target. Red: none (the time of day then falls back to its other photos).</div>
  <div id="cands"></div>
  <div id="photos"></div>
  <h2>Notes for Claude</h2>
  <textarea id="notes" style="height:80px" placeholder="Anything else, such as: more mountains, fewer cities, calmer colours..."></textarea>
  <h2>Copy for Claude</h2>
  <div class="controls" style="margin:0 0 10px"><button id="copy">Copy</button><button id="reset">Start over</button><span id="copied" class="sub"></span></div>
  <textarea id="out" readonly></textarea>
</main>
<div class="lightbox" id="lb"><img alt=""></div>
<script>
const PHOTOS = __PHOTOS__;
const SLOTS = __SLOTS__, WEATHER = __WEATHER__, RENAMED = __RENAMED__, CANDS = __CANDS__;
const KEY = 'ridge-photo-picker-v1';
let stored = {};
try { stored = JSON.parse(localStorage.getItem(KEY) || '{}'); } catch {}
const state = Object.assign({ drop: {}, move: {}, want: {}, add: {}, notes: '', target: 3 }, stored);
// Choices saved under a photo's old name follow it to the new one; categories that no longer exist go.
const ren = k => RENAMED[k] || k;
state.drop = Object.fromEntries(Object.keys(state.drop).map(k => [ren(k), true]));
state.move = Object.fromEntries(Object.entries(state.move).map(([k, c]) => [ren(k), c]));
// Photos already removed from the app drop out of the saved choices.
Object.keys(state.drop).forEach(k => { if (!PHOTOS.some(p => p.key === k)) delete state.drop[k]; });
Object.keys(state.move).forEach(k => { if (!PHOTOS.some(p => p.key === k)) delete state.move[k]; });
const cats = SLOTS.flatMap(s => WEATHER.map(w => `${s}-${w}`));
Object.keys(state.move).forEach(k => { if (!cats.includes(state.move[k])) delete state.move[k]; });
Object.keys(state.want).forEach(c => { if (!cats.includes(c)) delete state.want[c]; });
const save = () => { try { localStorage.setItem(KEY, JSON.stringify(state)); } catch {} };
const cat = p => state.move[p.key] || (p.slot + '-' + p.weather);
const kept = () => PHOTOS.filter(p => !state.drop[p.key]);
const cap = s => s[0].toUpperCase() + s.slice(1);

function matrix() {
  const t = state.target, counts = {};
  kept().forEach(p => counts[cat(p)] = (counts[cat(p)] || 0) + 1);
  const added = {}; Object.values(state.add).forEach(c => added[c] = (added[c] || 0) + 1);
  let h = '<tr><th></th>' + WEATHER.map(w => `<th>${w}</th>`).join('') + '<th>all</th></tr>';
  SLOTS.forEach(s => {
    let sum = 0;
    h += `<tr><th>${s}</th>` + WEATHER.map(w => {
      const c = `${s}-${w}`, n = counts[c] || 0, want = state.want[c] || 0; sum += n;
      const cls = n === 0 ? 'none' : n < t ? 'short' : '';
      return `<td class="${cls}"><span class="n">${n}</span>${added[c] ? ` <span style="color:#8fd18f">+${added[c]} new</span>` : ''}${want ? ` <span class="sub">(want ${want})</span>` : ''}
        <div class="want"><button class="mini" data-c="${c}" data-d="-1">-</button>more<button class="mini" data-c="${c}" data-d="1">+</button></div></td>`;
    }).join('') + `<td><span class="n">${sum}</span></td></tr>`;
  });
  document.getElementById('matrix').innerHTML = h;
  const drops = Object.keys(state.drop).length, adds = Object.values(state.want).reduce((a, b) => a + b, 0);
  document.getElementById('totals').textContent = `${kept().length} kept of ${PHOTOS.length} · ${drops} to drop · ${Object.keys(state.move).length} moved · ${adds} new asked for`;
}

function cards() {
  const opts = SLOTS.flatMap(s => WEATHER.map(w => `${s}-${w}`));
  let h = '';
  SLOTS.forEach(s => {
    h += `<h2>${s}</h2>`;
    WEATHER.forEach(w => {
      const list = PHOTOS.filter(p => p.slot === s && p.weather === w);
      if (!list.length) return;
      h += `<h3>${s} · ${w}</h3><div class="grid">` + list.map(p => {
        const d = !!state.drop[p.key], m = state.move[p.key];
        return `<div class="card ${d ? 'drop' : ''} ${m ? 'moved' : ''}">
          <img loading="lazy" src="${p.src}" data-k="${p.key}" title="Click to ${d ? 'keep' : 'drop'}">
          <div class="meta"><div class="row"><b>${p.key}</b><span class="tag ${d ? 'drop' : 'keep'}">${d ? 'DROP' : 'KEEP'}</span></div>
          <div>${p.title}${p.author ? ' · ' + p.author : ''}</div>
          <div class="row"><select data-m="${p.key}">${opts.map(o => `<option ${o === cat(p) ? 'selected' : ''}>${o}</option>`).join('')}</select>
          <button class="mini" data-v="${p.src}">View</button></div></div></div>`;
      }).join('') + '</div>';
    });
  });
  document.getElementById('photos').innerHTML = h;
}

function candCards() {
  const pairings = Object.keys(CANDS).filter(p => CANDS[p].length);
  if (!pairings.length) { document.getElementById('cands').innerHTML = ''; return; }
  let h = '<h2>New photos to choose from</h2><div class="sub">From Wikimedia Commons (Quality and Featured pictures, free licences, at least 2400 px wide). Click to add one; FEATURED ones are listed first.</div>';
  pairings.forEach(p => {
    const picked = Object.values(state.add).filter(c => c === p).length;
    h += `<h3>${p.replace('-', ' · ')} · ${CANDS[p].length} found${picked ? ' · ' + picked + ' added' : ''}${state.want[p] ? ' · you asked for ' + state.want[p] : ''}</h3><div class="grid">` +
      CANDS[p].map(c => {
        const on = state.add[c.file] === p;
        return `<div class="card ${on ? 'moved' : ''}"><img loading="lazy" src="${c.thumb}" data-a="${c.file}" data-p="${p}" title="Click to ${on ? 'remove' : 'add'}">
          <div class="meta"><div class="row"><b>${c.file.replace(/^File:/, '').slice(0, 34)}</b><span class="tag ${on ? 'keep' : ''}">${on ? 'ADD' : (c.featured ? 'FEATURED' : '')}</span></div>
          <div>${c.licence}${c.author ? ' · ' + c.author.slice(0, 40) : ''}</div>
          <div class="row"><span>${c.w} x ${c.h}</span><button class="mini" data-v="${c.thumb}">View</button></div></div></div>`;
      }).join('') + '</div>';
  });
  document.getElementById('cands').innerHTML = h;
}

function summary() {
  const lines = ['Ridge photo picks:'];
  const drops = Object.keys(state.drop).sort();
  lines.push('Drop (' + drops.length + '): ' + (drops.join(', ') || 'none'));
  const moves = Object.entries(state.move).sort();
  lines.push('Move: ' + (moves.map(([k, c]) => `${k} -> ${c}`).join(', ') || 'none'));
  const want = Object.entries(state.want).filter(([, n]) => n > 0).sort();
  const adds = Object.entries(state.add).sort((a, b) => a[1].localeCompare(b[1]));
  lines.push('Add (' + adds.length + '): ' + (adds.map(([f, p]) => `${p}: ${f}`).join(' | ') || 'none'));
  lines.push('Find new photos: ' + (want.map(([c, n]) => `${c} ${n}`).join(', ') || 'none'));
  lines.push('Target per pairing: ' + state.target);
  if (state.notes.trim()) lines.push('Notes: ' + state.notes.trim());
  document.getElementById('out').value = lines.join('\n');
}

const render = () => { matrix(); candCards(); cards(); summary(); save(); };

document.addEventListener('click', e => {
  const t = e.target;
  if (t.dataset.a) { state.add[t.dataset.a] === t.dataset.p ? delete state.add[t.dataset.a] : state.add[t.dataset.a] = t.dataset.p; render(); }
  else if (t.dataset.k) { state.drop[t.dataset.k] ? delete state.drop[t.dataset.k] : state.drop[t.dataset.k] = true; render(); }
  else if (t.dataset.c) { const c = t.dataset.c; state.want[c] = Math.max(0, (state.want[c] || 0) + +t.dataset.d); if (!state.want[c]) delete state.want[c]; matrix(); summary(); save(); }
  else if (t.dataset.v) { const lb = document.getElementById('lb'); lb.querySelector('img').src = t.dataset.v; lb.style.display = 'flex'; }
  else if (t.closest('#lb')) document.getElementById('lb').style.display = 'none';
});
document.addEventListener('change', e => {
  const k = e.target.dataset.m; if (!k) return;
  const p = PHOTOS.find(x => x.key === k), home = p.slot + '-' + p.weather;
  e.target.value === home ? delete state.move[k] : state.move[k] = e.target.value; render();
});
document.getElementById('target').value = state.target;
document.getElementById('target').oninput = e => { state.target = +e.target.value || 0; matrix(); summary(); save(); };
document.getElementById('notes').value = state.notes;
document.getElementById('notes').oninput = e => { state.notes = e.target.value; summary(); save(); };
document.getElementById('fill').onclick = () => {
  const counts = {}; kept().forEach(p => counts[cat(p)] = (counts[cat(p)] || 0) + 1);
  state.want = {};
  SLOTS.forEach(s => WEATHER.forEach(w => { const c = `${s}-${w}`, n = state.target - (counts[c] || 0); if (n > 0) state.want[c] = n; }));
  matrix(); summary(); save();
};
document.getElementById('copy').onclick = async () => {
  const out = document.getElementById('out'); out.select();
  try { await navigator.clipboard.writeText(out.value); } catch { document.execCommand('copy'); }
  document.getElementById('copied').textContent = 'Copied. Paste it into Claude.';
};
document.getElementById('reset').onclick = () => { if (confirm('Clear every choice on this page?')) { try { localStorage.removeItem(KEY); } catch {} location.reload(); } };
render();
</script></body></html>
'''

# New photos to choose from (build/photo-candidates.json, from a Wikimedia Commons search): pairing -> list.
CANDS = os.path.join(ROOT, 'build', 'photo-candidates.json')
candidates = json.load(open(CANDS, encoding='utf-8')) if os.path.exists(CANDS) else {}
for pairing in candidates:
    candidates[pairing].sort(key=lambda c: not c.get('featured'))

os.makedirs(os.path.dirname(OUT), exist_ok=True)
html = (PAGE.replace('__PHOTOS__', json.dumps(photos, ensure_ascii=False))
        .replace('__SLOTS__', json.dumps(SLOTS)).replace('__RENAMED__', json.dumps(RENAMED)).replace('__CANDS__', json.dumps(candidates, ensure_ascii=False)).replace('__WEATHER__', json.dumps(WEATHER)))
with open(OUT, 'w', encoding='utf-8') as f:
    f.write(html)
print(f'{len(photos)} photos -> {OUT}')
