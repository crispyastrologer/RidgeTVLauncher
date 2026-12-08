# Ridge: design

Mood: Teenage Engineering and Nothing. Black, off-white and greys, one red accent, monospace labels in capitals, a dot-matrix clock, a faint dot grid over everything.

## Tokens
| Token | Value |
|---|---|
| ink / background | #0A0A0A |
| paper / text | #F2F2F0 |
| grey text | #B9B7B1 |
| muted text | #8A8A87 |
| accent | #FF3B1F (sun, focus ring, progress, badges, location dot) |
| glass | rgba(20,20,21,0.72) with 1 px rgba(255,255,255,0.22) border |
| dot grid | 1.2 px dots, rgba(255,255,255,0.07), every 22 px |

Fonts (Google Fonts): Doto 900 for the clock (or Big Shoulders Display 700, Jost 200, Orbitron 500 in Settings › Style), Space Mono for labels (uppercase, 1.5 to 2 px tracking), Inter 600 for show titles.

## Layout at 1920 × 1080 (scale to the TV's resolution)
- Margins: 96 px left and right, 64 px top.
- Clock: 360 px Doto, centred, top 130 px, letter-spacing -5 px; drawn at 85% of that (`CLOCK_SCALE`, about 306 px) with the bottom of the digits where the full size puts it, so placements and cut-outs still line up. Only the front ridge's peaks touch the bottom of the digits, so the time stays easy to read from the couch (changed after the first test on a real TV).
- Wallpaper layers (SVG, viewBox 0 0 1920 1080): sky gradient #1E2023 → #3A3B3D → #77736C → #2A2B2D; red sun r 46 at (1520, 300); back ridge #4A4B4D; clock; mid ridge #232427 (peaks around y 440 to 470, covering the bottom of the digits); front ridge #0A0A0A. Exact paths are in `design/mockup.html`.
- Dock: top 836 px, 1 to 7 circles of 112 px, 40 px apart, centred, monogram placeholder in the mockup (use real app icons).
- Shelf: 480 px tall, 40 px top padding, header row then four cards 414 × 233 px, 24 px gap, 20 px radius.
- Profile pills: 56 px tall, 40 px initial circle.

## Focus and selection
- **Red ring = where focus is.** 4 px accent ring (6 px on dock apps), on everything focusable: dock apps, profile pills, the gear, settings sections and controls, wallpaper thumbnails.
- **Off-white fill = what's chosen.** The active profile, the °C/°F or on/off option in use, apps already in the dock. Focus and choice can sit on the same control.
- Keep watching cards are the exception: they use a 4 px off-white ring, as before.

## Home additions
- Gear button: 70 px circle (the same height as the profile group), rgba(10,10,10,0.55) with a 1 px rgba(255,255,255,0.18) border, 30 px stroke icon, 16 px to the right of the profile group. When focused: off-white fill, ink icon, red ring.
- Shelf empty state: a dashed 1 px rgba(255,255,255,0.2) box, 233 px tall, 20 px radius, muted Space Mono 18 px centred.

## Settings layout at 1920 × 1080
- Full screen, ink background with the dot grid.
- Left column: x 96, top 64, 400 px wide. Kicker "● SETTINGS" (red dot, Space Mono 22 px), then section buttons 72 px tall, fully round, Space Mono 22 px, grey text. The open section gets rgba(255,255,255,0.08) and off-white text; a focused one gets an off-white fill, ink text and the red ring.
- Divider: 1 px rgba(255,255,255,0.1) at x 552.
- Right side: from x 616 to 96 px from the right edge. Title Inter 600 52 px, description Space Mono 17 px muted, then rows.
- Row: at least 96 px tall, 28 px radius, glass fill, 1 px rgba(255,255,255,0.12) border, 14 px apart. Label Inter 500 28 px on the left, value in Space Mono 20 px grey, controls on the right.
- Control: 56 px pill, 1 px rgba(255,255,255,0.22) border, Space Mono 18 px. Chosen: off-white fill. Destructive confirm: accent fill with ink text.
- Dock section: current dock as 88 px circles, 28 px apart; the one being moved lifts 14 px, scales to 1.1 and turns accent red. App grid: 5 columns, 156 px tiles, 24 px radius, 60 px icon circle.
- Wallpaper thumbnails: 216 × 122 px, 16 px radius, 20 px apart; the one in use has a 2 px off-white outline.
- Footer: key hints in Space Mono 16 px at the bottom of the right side ("OK SELECT", "BACK SECTIONS").

## Wallpaper scenes
Pictures, not vector layers: four places in four times of day (`assets/scenes/<scene>-<time>.jpg`, 1920 × 1080). Style: minimal flat vector illustration, soft gradients, gentle haze between layers, a faint grain, no outlines; open sky in the upper half, the skyline at about 40 to 45% of the height, the sun or moon in the outer right quarter, a calm darker bottom quarter for the dock. Prompts and palettes are in `tools/scene_gen.py` and `design/scene-lab/prompts.md`.
| Scene | Palette |
|---|---|
| Mountains | restrained, per time: soft blues and blue-greys by day, lavender and blush at dawn, peach and rose over dusky blue at sunset, navy and indigo with an amber boat lantern at night (the household's own picture; no Gemini palette) |
| Dunes | sand #AF6C4F, #C29367, #DDBF89, plum and charcoal shadows #583B40, #26272C |
| Skyline | fog in cool blues and greys over a low concrete wall, a warm orange doorway and sign, amber street lamps and a taxi (the household's own pictures; no Gemini palette) |
| Sea | deep blue #143F83 through lilac #888CAF to peach #F6AD8A, foreground #1A2344 |

Scrim over a scene: black at 45% at the top, 10% at 35% of the height, 8% at 60%, 60% at the bottom (lighter than a photo's; the pictures are calm and already darker below).

Movement, on the 1920 × 1080 grid (`SceneFx.kt`; `design/scene-lab/animated.html` shows the same in a browser):
- Bright skies (dawn and day) are deepened from the top down to just below the digits, by `shade` in `scenes.json` (0 to 0.5, from how bright the sky behind the clock is), so the white clock reads.
- Sun or moon glow: a radial glow in the picture's own sun colour, 3.4 × its radius (4.2 × at night), at 10 to 17% (7 to 14% at night), breathing over about 14 s.
- Stars (night): 30 to 48 white dots of radius 1 to 2 px, twinkling between 12 and 72%.
- Glints (Mountains, Sea): 40 short 3 px bars on the water, gathered under the sun or moon and wider toward the front, in the sun's colour mixed 45% with white, additive, fading in and out at up to 40% (70% at night) and drifting a few pixels.
- Lights: a warm glow (#FFB46A) of radius 46 px over each lamp, lantern or doorway, at 12 to 28%, flickering softly.
- Birds (dawn, day, sunset): two to four small V shapes, #26222E at 55%, 2.2 px strokes, flapping, crossing right to left at 75 px/s about every 80 s, between y 240 and 400, hidden where they pass behind the digits.

Your photo: cover crop, clock in front, scrim rgba(0,0,0,0.6) at the top fading to 0.15, and 0.75 at the bottom.

## Weather effects
All values on the 1920 × 1080 canvas, drawn in front of the picture and clock. (The mockup's sun glow, rays, clouds, sky tints and stars belonged to the old vector scenes; the pictures have their own sky.)
- Rain: #D2D6DA streaks, 1.8 px (1.2 px drizzle), 24 to 46 px long (64 px storm), 16 to 42% opacity, falling 1200 to 1650 px/s (up to 2100 px/s storm), slanted 12% (22% storm).
- Snow: off-white dots of radius 1.5 to 4.5 px, 45 to 90% opacity, falling 40 to 110 px/s with a sideways sway.
- Mist: 8 wide soft bands, rgba(205,205,202) at 9 to 17%, from y 330 down, drifting in alternating directions.
