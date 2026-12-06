# Ridge scene prompts

Four scenes, each in four times of day (dawn, day, sunset, night), to match Ridge's photo rotation.
`tools/scene_gen.py` sends these same prompts to Gemini for you; this page is for doing it by hand in any tool.
Make the **day** version of a scene first. Once you like it, make the other three from that image (see "Variants").

`tools/scene_prep.py` reads `design/scene-lab/generated/<scene>-<time>-from-<take>.jpg` (the names `scene_gen.py --from` writes;
the chosen take of each scene is set in its `BASE`), so save hand-made ones under those names.

## The style (shared by all four)

Paste this after each scene prompt:

```
Minimal flat vector illustration, smooth soft shapes with clean edges, no outlines, no fine texture.
Limited harmonious palette, soft gradients, gentle atmospheric haze where layers recede, a very subtle film grain.
Calm, quiet, lots of negative space. Widescreen 16:9 landscape composition for a TV screen.
No text, no letters, no logos, no signature, no watermark, no border, no frame.
```

## The layout (shared by all four)

Paste this too. It keeps room for Ridge's clock, status line and dock:

```
Composition: the upper half is open, empty sky with nothing in it except a soft sun or moon placed off-centre
in the right or left third. The main skyline of the landscape crosses the image at about 40 to 45 percent of
its height. The bottom quarter is simple and darker, with little detail. Any small focal detail sits in the
left or right third, a little below the skyline, never in the centre.
```

## Scenes

### Mountains: a misty lake
```
Two or three soft mountain ranges fading into haze, the far ones pale, the near ones deeper in tone,
standing behind a perfectly calm lake. Low mist lies on the water at the foot of the mountains. The
mountains are softly mirrored in the lake. A tiny rowing boat with one person sits on the water in the
right third.
```

### Dunes: a desert
```
Smooth, sculpted sand dunes with long curved crests and soft shadowed slip faces, overlapping in two or
three bands that fade into haze toward the horizon. A big open sky. A low sun in the left third. Fine wind
ripples on the nearest dune only.
```

### Sea: a cliff coast
```
A tall pale chalk cliff with a natural arch on the left side, a smooth beach curving away from it, and a
calm sea stretching to a flat horizon. A low sun in the right third lays a soft shimmering column of light
across the water. Thin wisps of cloud near the horizon.
```

### Skyline: a city street at blue hour
```
A quiet city street at blue hour in thick soft haze. Tall simple building blocks fade into the haze in
the distance, their tops lost in fog. On the far left, one dark building wall rises out of frame. At its
foot, a small shop with a glowing warm orange doorway and two tiny silhouetted people in it. A single
street lamp with a soft halo beside it. Far down the street on the right, the small glowing headlights of
a taxi. Mostly shades of blue, with the doorway and lamps the only warm light.
```

## Time of day

Add one of these lines to the scene prompt:

- **Dawn:** `At dawn: a soft pink and peach sky, pale light, the sun just above the horizon, cool shadows.`
- **Day:** `In soft daylight: a clear pale sky, gentle even light, the sun high and small.`
- **Sunset:** `At sunset: a warm amber and coral sky, long soft light, the sun low and glowing.`
- **Night:** `At night: a deep blue sky with a few faint stars and a small bright moon, cool moonlight, any windows or lamps glowing warm.`

## Variants

To keep the four times of day the same place, start from the day image rather than a new prompt:

```
Use this image. Keep exactly the same scene, composition, shapes and style. Change only the time of day:
<paste one of the time-of-day lines above>
```

## Per tool

- **ChatGPT (image generation):** ask for "a 16:9 landscape image" at the start. For variants, upload the day image with the Variants text.
- **Gemini:** the same. Ask for 16:9, and for variants use the day image with the Variants text.
- **Midjourney:** add `--ar 16:9 --style raw` at the end. For variants, use the day image as a style reference (`--sref <url>`) or Vary (Region) on the sky.
- **Firefly:** set the aspect ratio to Widescreen (16:9) and the content type to Art. Use the day image as a Structure reference for the variants.

## Checks before we use one

- It's at least 1920 × 1080, and 16:9 or wider.
- The middle of the sky is empty from about 15% to 45% of the height: that's where the clock goes.
- The skyline is clean and crisp where it crosses the middle, so Ridge can tuck the bottom of the clock behind it.
- The bottom quarter is calm enough for the dock icons to stay readable.
- The tool's terms let you use the images in an open-source app (most paid plans do; check yours).
