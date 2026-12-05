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

Fonts (Google Fonts): Doto 900 for the clock, Space Mono for labels (uppercase, 1.5 to 2 px tracking), Inter 600 for show titles.

## Layout at 1920 × 1080 (scale to the TV's resolution)
- Margins: 96 px left and right, 64 px top.
- Clock: 360 px Doto, centred, top 130 px, letter-spacing -5 px. Only the front ridge's peaks touch the bottom of the digits, so the time stays easy to read from the couch (changed after the first test on a real TV).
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
All on a 1920 × 1080 viewBox, with the red sun (r 46) in the back layer and the last front layer #0A0A0A. Front layers should reach roughly y 400 to 455 across the middle (the dot clock's digits end near y 472), so they cover the bottom of the digits.
| Scene | Sky gradient | Back | Middle |
|---|---|---|---|
| Mountains | #1E2023 → #3A3B3D → #77736C → #2A2B2D | ridge #4A4B4D | ridge #232427 |
| Dunes | #221F1C → #4A423A → #857767 → #2A2521 | dune #5E554B | dune #2E2925 |
| Skyline | #1C1E24 → #34363E → #6E6A66 → #26272B | far towers #45464B | near towers #222327 |
| Sea | #1E2124 → #3B3E41 → #7C7A74 → #2A2C2F | headland #4A4B4D | sea #26292C, horizon at y 425, red sun reflections |

Your photo: cover crop, clock in front, scrim rgba(0,0,0,0.6) at the top fading to 0.15, and 0.75 at the bottom.

## Weather effects
All values on the 1920 × 1080 canvas. Exact behaviour is in `design/mockup.html` (press W to cycle conditions).
- Sun glow: radial rgba(255,120,80) at 32% fading out over 560 px, plus a core rgba(255,170,130) at 28% over 220 px, pulsing ±15% over about 8 s. Rays: 12 wedges about 5° wide and 950 px long, rgba(255,205,175) at 5 to 8.5%, additive, turning once every 4 minutes or so. Halved for some cloud.
- Clouds: soft radial puffs, rgba(225,223,218) at 13 to 18%, or rgba(120,122,126) at 22% for rain and storms, drifting 5 to 14 px/s.
- Sky tints: overcast rgba(18,20,23,0.35), drizzle 0.3, rain rgba(14,16,19,0.42), storm rgba(6,7,10,0.55), fog rgba(150,150,148,0.1), snow rgba(205,210,215,0.07). Night uses each scene's own night sky and layer colours (deep blues, violet for Dunes) instead of a dark wash.
- Rain: #D2D6DA streaks, 1.8 px (1.2 px drizzle), 24 to 46 px long (64 px storm), 16 to 42% opacity, falling 1200 to 1650 px/s (up to 2100 px/s storm), slanted 12% (22% storm).
- Snow: off-white dots of radius 1.5 to 4.5 px, 45 to 90% opacity, falling 40 to 110 px/s with a sideways sway.
- Mist: 8 wide soft bands, rgba(205,205,202) at 9 to 17%, from y 330 down, drifting in alternating directions.
- Stars: 150 dots in the top half, twinkling between 0 and 65% opacity.
- Sun state: dimmed 35% for fog, drizzle and snow; hidden for overcast, rain and storms; off-white moon at night, 28% smaller, with a fainter halo. The Sea scene's red reflections follow the sun.
