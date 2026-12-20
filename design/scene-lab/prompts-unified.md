# One look for all four scenes (sunset first)

Today the four sunsets are four different styles:

| Scene | What it looks like now |
|---|---|
| Mountains | soft pastel flat vector, gentle haze: the calmest of the four |
| Dunes | one saturated orange, smooth poster shapes, heavy grain |
| Sea | crisp hard-edged vector, strong blue sky against an orange glow |
| Skyline | a photograph: grey, real concrete, real light |

The new look sits between them. Every scene is a quiet, precise 3D render with matte materials and real haze, in one shared colour grade. It feels "tech" because of how clean and exact it is, plus one small man-made light in each scene. There's nothing sci-fi in it.

## How to run it (one take at a time)

1. **Mountains first.** Attach the current `mountains-sunset.jpg` and paste the shared style, the shared layout and the Mountains block. Repeat until one take feels right. That take is the **style anchor**.
2. **The other three.** Attach two pictures: the anchor, and that scene's current sunset. Start with this line, then the shared style, the layout and the scene's block:
   > Image 1 is the style reference: match its rendering, materials, light, haze, colour grade and grain exactly. Image 2 is the place and composition to keep: same layout, same landmarks, same horizon height.
3. Once all four sunsets match, make dawn, day and night from each sunset with the old "Variants" prompts in `prompts.md`.

## Shared style (paste into every prompt)

```
Calm, precise, minimal 3D render of a landscape, like a high-end architectural visualisation or a
premium tech wallpaper. Simple clean forms with softly bevelled edges, matte materials (stone, sand,
concrete, still water), no outlines, no cartoon shading, no painterly brush strokes, not a photograph.
Soft volumetric haze that thickens with distance, so far layers fade almost into the sky.
One shared colour grade: warm apricot and peach light near the sun, cooling through dusty rose to a
muted slate blue in the shadows and the upper sky. Gentle contrast, no pure black, no oversaturated
orange. A very fine, even digital grain.
One small man-made object in the scene carries a single tiny point of warm amber light, the only
artificial light in the picture. Quiet, serene, still, lots of empty space.
Widescreen 16:9 for a TV. No text, no letters, no logos, no signature, no watermark, no border.
```

## Shared layout (paste too: Ridge's clock, status line and dock need this)

```
The upper half is open sky with nothing in it except a low sun in the left or right third. In the
centre of the picture, a solid landform (a ridge, a dune crest, a cliff top or a wall) rises with a
clear, crisp top edge at about 35 to 45 percent of the image height, spanning at least the middle
third of the width: a large element will later be placed just above it and partly behind it, so
that edge must stay sharp against the sky, not lost in mist, and nothing tall may stand in front of
the centre. The bottom quarter is simple and darker with little detail. Small details sit in the
left or right third, never in the centre. Do not draw any clock, numbers or text.
```

Why: Ridge's clock sits centred and its digits tuck behind the scenery (Mountains' ridge, Sea's cliffs,
Dunes' crests, Skyline's wall). `tools/scene_prep.py` cuts the land out where it meets the sky, so the
edge must be clear; mist across it, or stars and thin poles, make the cut-out fail.

## Scenes at sunset

### Mountains
```
Sunset. Three soft mountain ranges fading into haze behind a perfectly still lake, mirrored in it.
Low mist on the water at their foot. Sun low in the right third, just above the ridges, laying a soft
path of light on the lake. In the right third, a tiny rowing boat with one person, and a small lantern
on its bow giving the single amber point of light.
```

### Dunes
```
Sunset. Smooth sculpted sand dunes with long curved crests and soft shadowed slip faces, in three
bands fading into haze toward the horizon. Big low sun in the right third, half behind the far dunes.
Fine wind ripples on the nearest dune only. Far away on a crest in the left third, a slender weather
mast with one small amber light at its tip.
```

### Sea
```
Sunset. A tall pale chalk cliff with a natural arch and a needle of rock on the left, a smooth beach
curving away from it, a calm sea to a flat horizon. Low sun in the right third with a soft column of
light on the water. Thin wisps of cloud near the horizon. On top of the cliff, a small white lighthouse
with its lamp lit amber.
```

### Skyline
```
Sunset in thick soft fog. A long low concrete wall across the lower middle of the picture, with a small
doorway glowing warm amber in it and two tiny silhouetted people. To its right, one tall slender street
lamp, lit. Beyond, tall simple tower blocks fade into the fog, their tops lost, the low sun a pale disc
through the haze in the right third. An empty wet road in front catches the light softly.
```
