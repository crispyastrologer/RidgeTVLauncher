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
