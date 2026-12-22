# Video prompts for Gemini

One video per time of day (day, sunset, night; dawn stays a still). Give Gemini the scene's picture for that time
(full size in `originals/`) and the prompt below. Then run `tools/scene_video.py`, and `tools/scene_train.py` if
something moves in front of the clock.

What every prompt keeps:
- The camera never moves, and nothing in the picture changes shape or place: `scene_prep.py` cuts the clock out
  using the still, so the scenery must stay put.
- The area where the clock sits stays calm, so the digits behind the scenery don't shimmer.
- The motion is slow and repeats, and the last second looks like the first, so the loop's fade doesn't show.

## Outpost

Pictures: `originals/outpost2-day.jpg`, `outpost2-sunset.jpg`, `outpost2-night.jpg`.

> Animate this exact illustration into a calm, seamlessly looping 8-second video. The camera is completely locked:
> no pan, zoom, parallax or shake. Keep the composition, colours, lighting and painted texture exactly as they are;
> do not add, remove, move or redraw anything. The snowfield, the cliffs, the radar dome, the hut, the mast and the
> mountains stay perfectly still. No falling snow, no blowing snow, no people, no animals, no vehicles, no text.
>
> Only these move, slowly and gently:
> - the red light at the top of the mast blinks slowly, about once every two seconds;
> - the sea at the foot of the cliff ripples softly, with small waves lapping at the rocks;
> - the thin clouds drift a little to the right;
> - [TIME OF DAY LINE]
>
> The last frame must match the first frame, so the video loops without a visible jump.

Time of day line, one per video:
- Day: `sunlight glints faintly on the water.`
- Sunset: `the warm light on the snow and the clouds glows softly, without the sun moving.`
- Night: `a soft green aurora ripples slowly across the sky above the mountains, and a few stars twinkle; the aurora
  stays in the sky and never crosses the snow, the dome or the mast.`

### Day and night from the sunset video

The sunset video came first; day and night are made from it, so all three move the same way. Give Gemini the
sunset video, the time's picture (`originals/outpost2-day.jpg` or `outpost2-night.jpg`) as the look to match, and:

> Recreate this exact video as [a clear midday scene / a night scene], matching the colours and light of the
> attached picture. Keep everything else exactly as it is: the same locked camera, the same composition, the same
> painted style, and the same motion with the same timing (the blinking red light, the sea, the clouds). Do not
> add, remove, move or redraw anything except as described below.
>
> Add one small ship: a little red-and-white supply ship sailing slowly from the left edge of the picture towards
> the cliff, on the open sea at the left, and passing out of sight behind the cliff. The sea is empty for the first
> and the last second of the video, so the video still loops without a jump. The ship stays on the water at the
> left and never crosses the snowfield, the dome or the mast. It leaves only a faint wake that fades before the end.
> [Night only: the ship has small warm lights on deck, and a soft green aurora ripples slowly in the sky above the
> mountains; the aurora stays in the sky.]

### Night with a snowcat (an object that passes in front of the clock)

Like City's train: a snowcat drives along the snow ridge the clock sits behind, so it passes in front of the
digits, and `tools/scene_train.py` cuts it out of the clock. Give Gemini `originals/outpost2-night.jpg` (or the
sunset video, starting with "Recreate this exact video as a night scene, matching the attached picture." instead of
the first sentence) and:

> Animate this exact illustration into a calm, seamlessly looping 8-second night video. The camera is completely
> locked: no pan, zoom, parallax or shake. Keep the composition, colours, lighting and painted texture exactly as
> they are; do not add, remove, move or redraw anything except as described below. The snowfield, the cliffs, the
> radar dome, the hut, the mast and the mountains stay perfectly still. No falling or blowing snow, no people, no
> text.
>
> Add one small snowcat: a little boxy tracked vehicle, dark red with a lit cabin window and two warm headlights,
> in the same painted style. It enters from the right edge of the picture after the first second and drives slowly
> and steadily to the left along the top of the snow ridge to the right of the station, towards the hut, and
> passes out of sight behind the hut before the last second. Its headlights cast a soft glow on the snow just ahead
> of it. It stays the same size all the way, keeps to the ridge line, and leaves no tracks or trail in the snow.
> The snowfield is empty for the first and the last second of the video, so the video loops without a jump.
>
> Also moving, slowly and gently: the red light at the top of the mast blinks about once every two seconds, the sea
> at the foot of the cliff ripples softly, and a soft green aurora ripples slowly in the sky above the mountains
> (it stays in the sky). The last frame must match the first frame.

### Day with a ship behind the cliff

Give Gemini `originals/outpost2-day.jpg` and:

> Animate this exact illustration into a calm, seamlessly looping 8-second video. The camera is completely locked:
> no pan, zoom, parallax or shake. Keep the composition, colours, lighting and painted texture exactly as they are;
> do not add, remove, move or redraw anything except as described below. The snowfield, the cliffs, the radar dome,
> the hut, the mast, the mountains and the sky stay perfectly still. No falling or blowing snow, no people, no birds,
> no text.
>
> Add one small ship: a little red-and-white supply ship in the same flat painted style, small enough to fit easily
> on the strip of sea at the left. It enters from the left edge of the picture after the first second and sails
> slowly and steadily to the right across the sea, then passes behind the cliff and is completely hidden by it
> before the last second. It stays the same size, stays on the water, and never appears in front of the cliff, the
> snow or the sky. Its wake is only a thin, faint line on the water that has completely faded by the end. The sea is
> empty for the first and the last second of the video, so the video loops without a jump.
>
> Also moving, slowly and gently: the red light at the top of the mast blinks about once every two seconds, and the
> sea ripples softly with small waves at the foot of the cliff. Nothing else changes. The last frame must match the
> first frame.

Lessons from the night take: anything not in the picture (an aurora) fades in from nothing and flickers, so add it
to the still first; ask for no tracks or wake that outlast the loop, and for the moving object to be fully gone
before the end.

## Observatory

Pictures: `originals/observatory-day.jpg`, `observatory-sunset.jpg`, `observatory-night.jpg`. The clock sits behind
the mesa's flat top, so nothing moves there; each time has one small moving thing away from it.

Shared start for all three:

> Animate this exact illustration into a calm, seamlessly looping 8-second video. The camera is completely locked:
> no pan, zoom, parallax or shake. Keep the composition, colours, lighting and painted texture exactly as they are;
> do not add, remove, move or redraw anything except as described below. The mesas, the desert, the observatory
> buildings, the domes and the mast stay perfectly still. No dust, no heat haze, no people, no animals, no text.
> The red lights on the mast and on the small post blink slowly, about once every two seconds.

Then add one of these, and end with: "Nothing else changes. The last frame must match the first frame."

- Day: `Add one small white rover with a thin antenna, in the same flat painted style. It enters from the left
  edge after the first second and drives slowly and steadily to the right across the flat desert in front of the
  big mesa, then passes out of sight behind the observatory building before the last second. It stays the same size,
  stays on the ground, kicks up no dust and leaves no tracks. The desert is empty for the first and the last second.`
- Sunset: `The large telescope dome turns slowly a little to the left and then back again, ending exactly where it
  started, with its open slit facing the same way as in the first frame. Long shadows stay exactly as they are.`
- Night: `One small, faint satellite, a single point of light, glides slowly and steadily from the upper left to the
  upper right of the sky, high above the mesa, entering after the first second and leaving the picture before the
  last second. A few stars twinkle very gently. No aurora, no shooting stars, no glow in the sky.`

## Coast

Pictures: `originals/coast-day.jpg`, `coast-sunset.jpg`, `coast-night.jpg`. The clock sits in the sky over the
headland, so the sky stays still; the movement is low down, on the sea and the weather mast.

Shared start for all three:

> Animate this exact illustration into a calm, seamlessly looping 8-second video. The camera is completely locked:
> no pan, zoom, parallax or shake. Keep the composition, colours, lighting and painted texture exactly as they are;
> do not add, remove, move or redraw anything except as described below. The cliffs, the headland, the rocks in
> the foreground, the distant hills and the weather mast stay perfectly still. The sky and its clouds do not move.
> No birds, no people, no text. The sea swells gently, small waves break softly at the foot of the cliffs and the
> spray there drifts slowly. The little wind cups on the mast turn steadily. The red light at the top of the mast
> blinks slowly, about once every two seconds.

Then add one of these, and end with: "Nothing else changes. The last frame must match the first frame."

- Day: `Add one small fishing boat, in the same flat painted style, far out on the sea. It sails in from the left
  edge of the picture after the first second, moves slowly and steadily to the right, staying the same size, and
  passes out of sight behind the big cliff before the last second. It never fades in or out: it only enters at the
  edge and leaves behind the cliff. The sea is empty for the first and the last second.`
- Sunset: `Add one small dark boat silhouette far out on the sea. It sails in from the left edge after the first
  second, slowly to the right through the sun's reflection on the water, and passes out of sight behind the big
  cliff before the last second. It never fades in or out. The sun stays exactly where it is and does not sink.`
- Night: `Add one distant boat, shown only as a small warm light with a faint reflection on the water, far out on
  the sea. It enters from the left edge after the first second, moves slowly to the right and passes out of sight
  behind the big cliff before the last second. It never fades in or out. The stars stay still, with at most a very
  gentle twinkle; no shooting stars.`
