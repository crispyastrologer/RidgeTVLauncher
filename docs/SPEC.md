# Ridge: spec

A minimal home screen for Google TV / Android TV that any household can set up. Out of the box there is one profile called Home; users rename it and add more in Settings. The location, dock and wallpaper in the mockup are only sample values.

## Screens and navigation

### Home (default)
- Full-screen wallpaper (see Wallpapers). Where a scene or photo has a cut-out, its scenery is drawn again over the big clock, so the landscape covers the bottom of the digits.
- Top centre, in line with the clock and the dock, its first line level with the profile switch: an accent dot, then date, town and weather on one line (SAT 5 DEC · LISBON · 8° LIGHT RAIN); under it, smaller and soft white, today's low to high as a row of small squares (the accent square at now), then air quality, UV and humidity. The town, the dot and the second line are hidden when weather is off. Photo clocks keep their digits below about y 175 so they never touch it (`tools/photo_masks.py`).
- Top right: the profile switch (one pill per profile, the active one filled off-white), then a round settings button with a gear icon. With only one profile, the switch is hidden and only the gear shows.
- Bottom: the dock, 1 to 10 round app icons chosen in settings. There is no "All" button: Right from the last dock app opens All apps.
- Under the dock: a small hint button, "↓ KEEP WATCHING · ALL APPS" (or "· DISNEY+" when an app is selected).
- Idle: after a minute with no button pressed on the home screen, the dock and its hint slide down and fade out, and the profile switch and gear fade, leaving the wallpaper, clock, weather and music card. The first button press only brings them back (it doesn't also open anything); coming back from Settings or another app counts as a press.
- While music plays and the home screen is showing, Ridge keeps the screen on (`keepScreenOn`), so the system screensaver doesn't cover it. With nothing playing, the TV's screensaver and sleep timers apply.
- **Screensaver.** Ridge can be the TV's screensaver (`dream/RidgeDream.kt`, `ui/Ambient.kt`): the active profile's wallpaper with the clock, date and weather line, as on the home screen but with nothing to press (any button wakes the TV). A scene keeps its movement (if Scene movement is on); a photo follows the time and weather; a solid stays that colour. It reads the saved settings and the last weather reading. The clock and top line drift a few pixels each minute (up to 16 across, 10 up or down), so nothing sits in one place for hours. Google TV hides other apps' screensavers from its menu, so Settings › Wallpaper › Screensaver (Ridge or TV's own) is only offered once Ridge Setup has granted WRITE_SECURE_SETTINGS: Ridge then sets `screensaver_components` itself, and TV's own puts back the one the TV had before. When it starts is still the TV's own setting.
- **Updates.** Ridge comes from GitHub, so nothing updates it. Once every 12 hours at most (when the home screen comes to the front) it asks GitHub's API for the latest release (`data/Updates.kt`; nothing about the TV is sent). When that version is newer, a small accent dot sits on the gear and Settings › TV settings says "Ridge 1.x.y is out" and to run Ridge Setup again, which installs over and keeps the settings. Otherwise that row reads "Up to date".

### Focus on Home
- Two rows: the top row (profile pills, then the gear) and the dock.
- Up from the dock moves to the top row, landing on the active profile (or the gear when there is one profile). Down returns to the dock.
- In the top row, Left and Right move focus without switching. OK on a pill switches to that profile; OK on the gear opens Settings.
- A focused pill or gear gets the red focus ring.

### Dock behaviour
- Moving focus along the dock selects that app: its circle turns off-white, scales to 1.14 and gets a red ring; its name appears under it. The others show no labels.
- Holding OK on a dock app or in All apps opens Android's App info page for it (Force stop, Uninstall, storage). Only the system may force-stop or uninstall an app, so Ridge hands over instead of drawing its own buttons (a Ridge menu was tried on 6 December and only led there anyway).
- OK on a focused app opens the app.
- Right from the last app opens **All apps**: every installed app, 7 to a row, sorted by name, in the chosen icon style. OK opens an app; Back returns to the dock with the last app focused. On the last app the hint adds "· RIGHT FOR ALL APPS".
- Left from the first app clears the selection. When no app is selected (for example, while focus is in the top row), Keep watching shows every app.

### Keep watching (press Down from the dock)
- The whole screen slides up 480 px (420 ms ease-out). The clock leaves the top, the dock stays visible, the Keep watching shelf appears below it.
- Pictures are ready before the shelf opens: Home preloads every card's picture in the background (four at a time) as soon as it has the list, decoded straight at card size, kept in memory, and web pictures are also kept on disk at card size (cache/card-art), so after a restart they show without the network.
- When an app moves on to the next video it can send the new title a moment before the new picture; a new title still showing the last title's picture waits for its own. A saved picture is checked once per run against the one the app shows and replaced if it belongs to another video.
- Shelf header: KEEP WATCHING, a chip saying ALL APPS or IN <APP>, and on the right WATCHING AS <NAME>.
- Four 16:9 cards, newest first: artwork, app name top right, thin red progress bar, title, one meta line (e.g. S4 E7 · 24 MIN LEFT · ENDS 09:27). A red NEW EPISODE badge when there is one waiting.
- Filter: with an app selected in the dock, only that app's items. With none selected, items from every app (in the dock or not) except music apps. An app counts as music when its `ApplicationInfo.category` is `CATEGORY_AUDIO`.
- With a music app selected, the shelf is titled KEEP LISTENING.
- OK on a card resumes it. Back or Up from the shelf returns to Home.
- Empty states, in the shelf's place, as one dashed box:
  - Media access not granted: "KEEP WATCHING NEEDS MEDIA ACCESS. TURN IT ON IN SETTINGS › KEEP WATCHING."
  - No history for this profile: "NOTHING HERE YET. WHAT <NAME> PLAYS WILL SHOW UP HERE."
  - No history for the selected app: "NOTHING FROM <APP> YET FOR <NAME>."

### Profiles
- 1 to 5 profiles. Each has its own history; whatever plays is recorded against the active profile.
- Switching profile updates the shelf immediately. Remember the last active profile.

### Settings
Opened from the gear. A full-screen page: section list on the left, the selected section on the right.

Navigation:
- In the section list, Up and Down change section, and the right side shows that section straight away. Right or OK moves into it. Back closes Settings and returns focus to the gear.
- Inside a section, controls sit in rows. Up and Down move between rows; Left and Right move within a row. Left from the first control in a row goes back to the section list. Back also goes back to the section list (or cancels whatever is in progress, such as a search or a dock move).
- Every change saves immediately. There is no Save button.

Sections:
1. **Profiles.** One row per profile: initial, name, ACTIVE tag on the active one, then RENAME and REMOVE. Rename and Add open the TV's on-screen keyboard; names are trimmed and capped at 12 characters. Remove needs a second OK: the button turns red and reads "OK AGAIN TO REMOVE"; moving away cancels. Removing a profile deletes its history; removing the active one switches to the first profile. Remove is not shown when only one profile is left. The ADD PROFILE row disappears at 5.
2. **Dock.** At the top, the current dock as a row of circles. OK on one picks it up (it turns red and lifts), Left and Right move it, OK or Back drops it. Below, a grid of every launchable app (5 columns) with its icon, name and state: IN DOCK · <position>, ADD, or DOCK FULL. OK adds an app to the end of the dock or removes it. At least one app stays in the dock; at most 10 (raised from 7 on 6 December; ten fit at full size).
3. **Weather.** Location row with a CHANGE button: it opens the keyboard, searches Open-Meteo's geocoding API and lists up to five matches ("Paris, Île-de-France, France"); OK picks one, Back cancels. The home screen shows it as "<place>, <region or country>". Units: °C or °F. Show weather: on or off.
4. **Wallpaper.** A row of thumbnails: Mountains, Dunes, Skyline, Sea (each as it looks at this time of day), then Photos. Below it, a row of solid colours: Black, Graphite, Silver, Accent. OK applies one; the one in use has an off-white outline and "· IN USE" after its name. Below: Weather effects on or off (on by default; needs weather on), with a scene chosen Scene movement on or off, then Screensaver: Ridge or TV's own (with Ridge Setup's permission; otherwise a note on how to get it).
5. **Clock.** 24 hour or 12 hour (12 hour shows no AM/PM, like 9:03). The time zone is always the TV's own.
   Look: Solid, Soft (80%, the default) or Glass (60%), how much the wallpaper shows through the digits.
6. **Keep watching.** Media access status (GRANTED, or NOT GRANTED with a red dot) and a CHECK AGAIN button. When not granted, show the steps to grant it (see Open questions).
7. **TV settings.** First the Ridge version and whether a newer one is out. Then: opens the TV's own Android settings (network, display, apps, accessibility, developer options) for anything Ridge does not cover. OK on the section name opens it too. Back or Home returns to Ridge.

Section order: Profiles, Dock, Weather, Wallpaper (with the Weather effects switch), Clock, Keep watching, TV settings.

### First run
On first launch, walk through four steps, each the same screen as its settings section, with one NEXT button (moving on without changing anything skips the step; Right from NEXT goes straight into the step): name your profiles, set your location, pick your dock apps, grant Keep watching access. Defaults if skipped: the single "Home" profile, weather off, a dock of the first few installed video apps, the Mountains wallpaper, 24 hour clock. (Not in the mockup yet.)

## Wallpapers
- **Scenes** are four drawn places, each in four pictures: dawn, day, sunset and night, made with Google's Gemini image model (`tools/scene_gen.py`, prompts in `design/scene-lab/prompts.md`) from one chosen take per scene, so the four times are the same place. Minimal flat vector style with soft haze: layered misty mountains over a lake with a small boat, warm dunes, white chalk cliffs with an arch on a calm sea, and a misty blue-hour street. Mountains, Skyline and Sea start from the household's own AI-made pictures, with the times of day redrawn from each by Gemini (Skyline keeps the original at night, Sea at sunset; Mountains has all four redrawn, in restrained palettes). Dunes by day and at night are the household's own redraws of the Gemini scene, softer and more natural in colour, with the sun and moon on the left and lanterns among the dunes at night.
  - The picture follows the time of day the same way the photos do: dawn and sunset are the hour or so around the real sunrise and sunset where the weather is set (rough hours without a forecast), night after that. It cross-fades over 1.5 seconds.
  - The full-size originals (2752 × 1536, every take) stay in `design/scene-lab/generated/` with their prompts, outside the app; Sea at sunset has its sun and its path on the water moved right, out from under the clock's digits (`MOVE_SUN`: painted out, each row refilled from either side, painted in again).
  - `tools/scene_prep.py` crops and resizes them into `assets/scenes/<scene>-<time>.jpg` (1920 × 1080), and writes `assets/scenes/scenes.json`. All four scenes have cut-outs (`<scene>-<time>-mask.png`) and one clock height for all four times, so the scenery covers the bottom of the digits: Mountains' far ridge and peak with the clock near the top, a little smaller (top 93, size 320), Sea's cliffs and arch (top 213), Dunes' crests with the clock lower, mid-screen (top 338). The model takes warm dawn and sunset skies for land, so Dunes uses one picture's outline for all four (`REF`, the night one) and traces each picture's own first edge below the sky near it, in both directions so a dune's side counts, ignoring stars. Sea's arch and needle and Skyline's lamp are too thin for that, and Mountains' far ridges are faint, so for these three the sky is what links to the top of the picture without crossing a clear edge, and the land is the rest that reaches the water (`FILL`), which drops stars and clouds. Skyline's clock sits just above the low wall (top 143), with the tall street lamp in front of its digits. "Clock behind scenery" applies to these scenes as it does to photos; off puts the clock at the top, in front.
  - **Movement.** Gentle, and only where the picture has something to move: the sun's or moon's glow breathes slowly, stars twinkle at night, glints shimmer on the water under the sun or moon (Mountains, Sea), lamps, lanterns and doorways glow and flicker a little (Skyline's doorway, sign, street lamps and taxi, only the doorway by day; the Mountains boat at night; Dunes camps at night), and about every 80 seconds a few birds cross the sky by day. The spots are in `scenes.json`: the sun, lights and water by hand, the stars from the model's sky. All of it sits in one layer over the picture and the clock, so a frame redraws only those few shapes. Settings › Wallpaper has a Scene movement switch (on by default, shown while a scene is chosen; `scene_motion`): off keeps the scene still, which saves about a quarter of one processor core on a Google TV Streamer. It also holds still when the TV's Remove animations setting is on.
- **Solid colours**, in Nothing's palette: Black, Graphite, Silver and Accent (the accent chosen in Style), each with a soft vignette and the dot grid. Rain and snow still fall over them; the sky effects don't apply.
  - On a light solid (Silver, or a light accent; yellows such as Amber and Lime always count as light) the home screen switches to black ink: clock, header, profile switch, hint, glass and the Keep watching shelf. Settings and All apps stay dark.
  - On the Accent solid, the focus ring and location dot turn near-black so they don't disappear into the background.
- **Your photo** fills the screen (cover crop) with the clock in front of it, plus a dark scrim at the top and bottom so the text and dock stay readable. There's no depth effect.

## Photos wallpaper
Settings, Wallpaper, Photos: a photo that suits the time of day and the live weather, from 89 bundled photos: 84 from Wikimedia Commons and five AI-made scenes from couch-tv (credits in `docs/PHOTO-CREDITS.md`).
Settings, Wallpaper keeps the Weather effects row near the top, under the scenes and solids. With Photos chosen, three things follow:
- Change: "With the weather" (default), "5 min", "15 min" or "30 min" (`photo_shuffle`, 0 for the weather). A timed choice ignores
  the time of day and the weather and shows any photo that's on, a new one at that interval, in the same shuffle without repeats.
- Choose photos, with "n of 89 on" and an Open button: the gallery opens as its own page in place of the Wallpaper section
  (Back returns to the Open button; moving to another section closes it). It has every photo by time of day (Dawn, Day, Sunset,
  Night), with All on and All off buttons above. OK on a photo puts it in the rotation or takes it out (out ones are dimmed and
  labelled Off; stored as `hidden_photos`). The rotation chooses among the photos that are on, falling back to any photo that's on
  when none fits; with none on, all are used. Holding OK shows a photo now and keeps it on whatever the time and weather
  (`pinned_photo`; its thumbnail is marked Showing).
- "Now showing" with the photo's credit, a "Hide this photo" button and, while a photo is chosen, "Back to rotation".
  Taking the chosen photo out also returns to the rotation.
- Files are named `<time>-<weather>-<n>.jpg`. Times: dawn, day, sunset, night. Weather: clear, cloudy (fog and mist too), haze (dust too), rain.
- Time of day comes from today's sunrise and sunset at the chosen place: dawn is 45 minutes before to 75 minutes after sunrise, sunset is 75 minutes before to 45 minutes after sunset. Without a forecast: dawn 6 to 8, day 8 to 16, sunset 16 to 18, night otherwise.
- Weather, best match first: clear: clear, haze. Some cloud: cloudy, clear. Overcast and snow: cloudy. Fog: cloudy, haze. Drizzle, rain and storms: rain, cloudy. If nothing in that time of day matches, any photo from that time of day.
- The photo changes every 30 minutes among the matches (the same pick for the whole half hour), in a shuffle without repeats: every match comes up once before any comes back, and whenever the time of day or weather changes, with a 1.5 second cross-fade.
- The sky effects are skipped (the photo is the sky); rain, snow, mist and lightning still fall in front. The clock sits in front of the photo with a soft shadow and the top and bottom scrim.
- night-clear-3, dawn-rain-5 and night-rain-3 have no cut-out (the model misreads the Milky Way, the aurora and the lightning), so the clock sits in front of them (`NO_MASK` in `tools/photo_masks.py`).
- Settings shows "Now showing: title, by author (licence, source)", the source being Wikimedia Commons or couch-tv.

## Weather effects
The wallpaper mirrors the weather at the chosen location, using the same Open-Meteo reading as the weather line (`weather_code` and `is_day`, refreshed every 30 minutes). Scenes and photos show their own sky and time of day, so the effects are what falls through the air in front of them. Changes cross-fade over about a second. Effects need weather on; turning them off leaves the plain picture.

| Condition | WMO codes | Effect |
|---|---|---|
| Clear, some cloud, overcast | 0 to 3 | Nothing extra: the picture's own sky |
| Fog | 45, 48 | Bands of mist drifting sideways across the picture and clock |
| Drizzle | 51 to 57 | Fine faint rain |
| Rain | 61 to 67, 80 to 82 | Slanted rain streaks in front of the picture and clock; light, moderate and heavy set the amount |
| Snow | 71 to 77, 85, 86 | Flakes of varying size falling and swaying |
| Storm | 95 to 99 | Heavy, more slanted rain and a soft lightning flash (sometimes double) every 6 to 13 seconds |

Layering: the effects sit above the picture, the clock and the scene's movement, and below the header and dock. The same applies to solid colours. (Until 1.4.2 the drawn scenes also had sky effects: a glowing sun with rays, clouds, sky tints, stars and a moon. The pictures have their own.)

Performance and comfort:
- Draw with one Compose `Canvas` per layer, driven by `withFrameNanos`. Particles are allocated once per condition change, not per frame. Caps: 340 rain streaks, 240 snowflakes.
- Pause the animation when the home screen isn't visible (another app in front, Settings open).
- If the system's animator duration scale is 0 (Remove animations in accessibility settings), draw a single still frame instead.
- Lightning stays soft (at most 20% white) and never faster than every 6 seconds.

## What apps report (tested on a Google TV Streamer, 30 November 2026)
Read with `adb logcat -s RidgeMedia` on a debug build while each app plays.

| App | Title | Episode | Artwork | Duration and position | Keep watching |
|---|---|---|---|---|---|
| Stremio | Show or film | Episode name ("Unholy Thoughts") | Yes | Yes | Works |
| Disney+ | Show | "S1:E8 Forever" | Yes | Yes | Works |
| YouTube | Video title | Channel name | Yes | Yes | Works |
| BBC iPlayer | Show | "Series 1: Episode 1" | No (Ridge borrows the episode picture from TVmaze) | Yes | Works |
| Prime Video | Empty; Ridge looks the content id up (below) | No | From the lookup | Position only, duration -1 (no progress bar) | Works via lookup |
| Netflix | Session but no metadata | No | No | No | Not possible |
| Channel 4 | No media session at all (3 programmes and the live channel, playing and paused, 1 Dec 2026) | No | No | No | Not possible |
| ITVX | No media session at all (3 titles, 1 Dec 2026) | No | No | No | Not possible |

- Resume opens the app's own "what is playing" screen while Ridge still holds it from the live session; otherwise it opens the app.
- **Up next:** when an episode is 90% watched (the credits usually start after that; it was 95% until 6 December, which missed episodes stopped at the credits), Ridge looks up the next aired episode on TVmaze (title only leaves the TV) and shows an "Up next" card with that episode's picture. For Stremio it opens the episode directly with `stremio:///detail/series/<imdb>/<imdb>:<season>:<episode>` (tested: lands on the episode's stream list). Other apps open at their home. For a profile that connected Trakt (from 6 December), the next episode comes from its Trakt progress instead (so episodes watched anywhere, in Stremio or on a phone, count) and the picture is TMDB's still for that episode; only for things that are clearly episodes ("S1 E2" in the subtitle, a season in the title, a Disney+ episode name), never YouTube videos or songs. When Trakt can't place the show, its progress is behind what Ridge saw finish (sending was off), or it has the whole show watched while Ridge just saw an episode finish (a rewatch: The Orville, 6 December), TVmaze names the episode after the one Ridge saw. Trakt's answers are kept 30 minutes.
- **Prime Video** leaves the title empty (the "PrimeVideo" text is its author field) and sends the content id as `MEDIA_ID` (`amzn1.dv.gti...`). Ridge fetches `primevideo.com/detail/<id>/` once per id, takes the name from the page title ("Prime Video: The Grinch") and the poster from `og:image`, and keeps it in memory (`PrimeTitles`). Only the id goes to Amazon. If Amazon changes that page, Prime items stop appearing until the parsing is updated.
- **Apps' own rows (from 1.2.0, adapted from alexandre-farah's Ridge 1.2.0):** with READ_TV_LISTINGS (granted over ADB; Ridge Setup does it) Ridge reads the rows apps post to Android TV: their "continue" rows (`watch_next_program`) and suggestion rows (`preview_program`). Continue rows join the shelf after Ridge's own history (skipping titles Ridge already has, and replacing the "opened" card for apps that post them); with an app selected, its suggestions follow, up to 12 cards. Cards open through the row's own link, held to the app that posted it. On the household TV, Stremio posts its continue row and YouTube its recommendations. Upright posters are shown whole.
- **Films without a picture:** Disney+ sends a film's title and length only. For a film card (no subtitle, an hour or longer) with no picture, Ridge looks the title up on TMDB (exact title, best known match) and saves the backdrop like an episode picture; each title is asked once per run. Added 6 December (Tron: Ares showed the Disney+ icon).
- **The same show twice:** Ridge's card and an app's own continue row count as the same show when their titles match after leaving out case, punctuation, bracketed tags and a trailing season ("Invincible - Season 4" from Prime's page and "Invincible" from Prime's row; fixed 6 December). A title that is only a season, like "Series 7 Killers", is kept whole.
- **Apps that jump back to the start at the end:** after an episode ends, Disney+ can report the same episode again at 0:00, which turned a nearly finished episode back into "from the start" and so no Up next came (The Orville, 6 December). From 80% watched, a jump back to the first 5% of the same episode (subtitles compared loosely: "About a Girl" and "S1:E3 About a Girl") keeps it finished; playing on past 5% records as usual. Logged as "went back to the start at the end".
- **Prime Video episodes and pictures** (13 December): an episode's page is its season's ("INVINCIBLE - SEASON 4"), so the card now shows the show ("Invincible") with "S4 E3 · I Gotta Get Some Air" (the episode's own title, out of capitals) instead of the season. The picture is the title's wide cover (`covershot`: an episode's still, a film's 16:9 key art) rather than the tall poster the page shares (`og:image`), which sat on Red One's card like an A4 sheet. Tall Prime pictures saved before are dropped once, and the card finds a wide one (TMDB's backdrop for a film).
- **Removing a card:** long-press OK on a card to take it off the shelf (Up next cards go with their finished episode). Focus moves to the next card, or back to the dock when the shelf is empty.
- **Music card (from 1.2.0, adapted from alexandre-farah's Ridge 1.2.0):** while a music app that keeps playing in the background (Spotify; also Amazon Music, Apple Music, Deezer, Tidal and YouTube Music where they do) has something playing or paused, a glass card (a little lighter than Ridge's usual glass, about 55%) sits under the clock: cover, song, artist and app, a progress bar in small blocks that moves on its own, and previous / play-pause / next sent to the app's session. Up from the dock reaches play-pause. A small close button (x) after next shows only while the card has focus; it, or Back on the card, closes the card and the Continue line, and focus goes back to the dock. It stays closed while the music goes on (song changes included, and after a restart) until music is played again: Ridge opens a music app (dock or Keep watching), or music starts after being paused or stopped for more than 4 seconds, even if that happened in the app while Ridge was away. It follows sessions only while Ridge is in front. When nothing is playing, the Continue listening line below shows instead.
- **Continue listening.** A pill under the clock with the last song played: "CONTINUE · <title> · <artist>", shown for 2, 6 (default) or 24 hours after it was last heard. Styles: Plain (an accent dot), Artwork (the cover in a circle, default) or Dots (the cover as a 9 x 9 dot matrix); Off hides it. Up from the dock reaches it, then the top row; OK opens the app.
  - Music apps are those that declare themselves audio apps, plus YouTube Music, Spotify, Amazon Music, Apple Music, Deezer, Tidal and SoundCloud. They never appear on Keep watching.
  - **YouTube Music on Google TV** (checked on the Streamer, 1 December 2026) is a mode of the YouTube app: songs play in YouTube's media session, with empty title and artist (only the cover and length), and playback stops when you press Home, so there is never anything live to show or control. Ridge files what plays as YouTube Music when YouTube was last opened from Ridge's YouTube Music icon (remembered across restarts), and saves it under the app's name with the latest cover: the pill reads "CONTINUE · YOUTUBE MUSIC". Opened some other way (voice, Google's home), songs land in YouTube's history instead. A music app that keeps playing in the background would show its real title.
- **Settings, Keep watching:** media access status; Recording On or Paused (nothing new is saved while paused); Continue listening style and how long it stays; Apps on the shelf, one row per dock app with Shown or Hidden and how much it reports (Full details, Title only, Opened only); Clear <profile>'s history (the first OK asks, a second OK clears, moving away cancels).
- **Opened cards.** Channel 4 and ITVX publish no media session, so Ridge can't know the show. When Ridge opens a dock app itself (dock, All apps or a card) it notes the time for the active profile; a dock app that has never recorded a real show gets one plain card: the app's icon, its name and "Opened 2 h ago · carry on in the app". OK opens the app at its own continue-watching row. Stored as a history row with an empty title; music apps are skipped. Apps opened some other way (voice, Google's home) aren't seen.
- `adb logcat -s RidgeMedia` shows why a session is skipped (no metadata, not playing, no title), with its state and metadata keys but no titles: the quick way to check a new app.

## Data
- Settings (DataStore): profiles (id, name), active profile id, dock (ordered package names), location (name, latitude, longitude), units, weather on/off, weather effects on/off, wallpaper (scene id or photo uri), clock format, first run done.
- History item (Room): profile id, package, title, subtitle, artwork uri, position ms, duration ms, deep link (nullable), updatedAt, isNewEpisode. Deleted with its profile.
- "Ends at" = now + (duration - position).
- Weather: Open-Meteo forecast (current temperature, weather code and is_day, daily high and low) for the chosen location, refreshed every 30 minutes; keep the last reading if a refresh fails. Location search: Open-Meteo geocoding. Neither needs a key.

## Header (from 1.2.0)
Four short lines, all ending before about x 400 so they never reach the clock: accent dot, town and date ("LISBON · THU 3 DEC"); the temperature now and the condition ("11° LIGHT DRIZZLE"); today's low to high as a row of 18 small squares in the launcher's dot style (lit up to now, the square for now in the accent colour, the rest faint), the low and high either side; air quality, today's peak UV and humidity as small pixel signs. The last two lines share one size and one soft white, so the block reads as one quiet column. Humidity and UV come with the Open-Meteo forecast, air quality from Open-Meteo's air-quality API (US AQI, "Dust" when dust is the story). Adapted from alexandre-farah's Ridge 1.2.0.

## Dock (from 1.2.0)
Apps sit on a glass pill (no dividers), 20 px of glass round every icon so its ends are concentric with the icons: a still snapshot of the wallpaper behind it (retaken when the wallpaper or weather changes, and every two minutes) drawn frosted (a 14 px blur: soft, but its shapes still read) with a little more saturation, lined up with the real one, a faint even tint, a hairline bright along the top and fading downwards, and a soft shadow outside the pill only (Style › Dock background: Glass (default) or Off; blur needs Android 12, tint only on 11). Icons are round with no outline and a soft 1.5 px edge (the TV upscales 1080p to 4K, so a hard edge shows steps); the focused app grows a little and gets a white edge and a soft mostly white glow, both following the circle; its name and a small dot sit just under the bar. The hint under the dock is a pill with thin lines either side, about 30 px clear of the bottom edge. The header's small lines carry a soft dark shadow on light ink so they read on bright sky.

## Home button
Google TV sends the remote's Home button to its own home screen whatever app holds the Home role. Ridge has a tiny accessibility service, `HomeWatch`, that catches the Home button itself (from 1.2.0, so Google's home never flashes up; every other button passes straight through, unrecorded) and still jumps over Google's home window if it opens some other way (package and class name only, no screen content). After an update that changes the service's abilities, switch it off and on once (Ridge Setup does it). It is switched on once over ADB, together with the Home role:

```
adb shell settings put secure enabled_accessibility_services app.ridge.launcher/app.ridge.launcher.home.HomeWatch
adb shell settings put secure accessibility_enabled 1
adb shell cmd role add-role-holder android.app.role.HOME app.ridge.launcher
```

Settings › TV settings › Restart the TV opens the TV's own power menu (Power off, Restart) through `HomeWatch` (`GLOBAL_ACTION_POWER_DIALOG`): only system apps may restart the TV (`REBOOT`, and TV Settings' reboot receiver and confirm page are closed to other apps), and no Settings page that apps may open has Restart on it. Checked on the Streamer, 6 December. With the helper off the button opens the TV's settings instead.

**The remote's favourites button.** Google TV's own home (`launcherx`, its coreservices process) handles the favourites button: the Google Home panel (`OPEN_SMART_HOME` into `dreamx`) or an app. Once Ridge holds the Home role, Android 14 blocks those starts as background activity launches (`BAL_BLOCK` in the log), so the button does nothing. Allowing launcherx `SYSTEM_ALERT_WINDOW` (`appops set com.google.android.apps.tv.launcherx SYSTEM_ALERT_WINDOW allow`) exempts it again; Ridge Setup does this, `tools/tv.ps1` records and restores it. Checked on the Streamer, 6 December: the Google Home panel opens.

Only one launcher's watch should be on at a time (setting the line above replaces any other). `tools/tv.ps1 restore` puts back whatever the snapshot recorded. Google's home stays installed and enabled: never disable it, the TV needs it to start. Checked on a Google TV Streamer (Android 14), 30 November 2026: Home from Stremio and YouTube lands on Ridge in under a second.

## Open questions
- **Media access without ADB.** On many Google TV builds the notification access screen is not reachable from Settings, so granting it may need ADB, which is too much to ask of most people. Check on a real Google TV whose settings expose it, and whether opening `Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS` from our app works. Until then, the settings page shows the ADB steps.
- **Getting a photo onto the TV.** Google TV has no general photo picker. Options: read the Pictures folder (needs a storage permission), a USB drive, or a small page served by the launcher on the local network that a phone can upload to. Decide before building Your photo.
- **App package and listener names** for the ADB command, once the project exists.

## To do next (agreed 30 November 2026)
Done on 30 November and 1 December: accent colour and clock fonts, the icon styles (Lawnicons, minimal-tv-icons), All apps, skyline clock cut-outs, redesigned scenes with night versions, solid wallpapers with a light home screen, Prime Video titles, opened cards for Channel 4 and ITVX, Keep watching settings, long-press to remove a card, the Continue listening line, the dock focus bug and performance work.
1. **Trakt library and "where to watch"** (agreed 1 December; mockup `design/library.html` approved and built 5 December: `data/Trakt.kt`, `data/Tmdb.kt`, `ui/Library.kt`, Settings › Library. Other apps than Stremio open at their start for now; "On my apps" is off by default because Stremio carries everything. Up next on the Keep watching shelf still comes from TVmaze.) The household's main wish: their Trakt lists on the TV, and an easy choice of which app to watch each title in.
   - *Library page:* Left from the first dock app opens it (mirroring Right for All apps). Tabs for each Trakt list (Watchlist first, then their own lists and liked lists), a poster grid, filters for Films or Shows and "On my apps".
   - *Detail panel:* poster, year, runtime, summary; for shows the next episode from Trakt progress; "Watch in" buttons with each app's real icon, best first; "Remove from watchlist".
   - *Where to watch:* Trakt gives IMDb and TMDB ids; TMDB's watch providers (JustWatch data, UK) say which services carry the title; Ridge shows only the installed ones. Stremio is always offered and opens the exact title by IMDb id. For other apps, test per app what lands closest (a search link, otherwise just the app) and label each button with what it does.
   - *Keep watching* (13 December) is the Library's first list, as on trakt.tv: films and episodes paused part way (`/sync/playback`, 1 to 95%) with how far in and what's left, then each show's next aired episode with "x of y watched"; one card per show (a paused episode wins), most recent first, as wide cards with TMDB's episode still (a film's backdrop). It replaced the poster list "Up next".
   - *Speed* (13 December): the Library used to take 15 to 20 seconds on Keep watching (two Trakt calls per show, one after another, then TMDB). Now those calls run eight at a time (about 2 seconds), each list's last result is kept on disk (`cache/trakt/<profile>/`) and shown at once while a fresh copy loads behind it, and Ridge fetches the lists, Keep watching and the watchlist in the background when a profile comes in and each time the home screen returns (at most every 10 minutes). Opening the Library is instant.
   - Prime Video cards saved with only the season's name ("INVINCIBLE - SEASON 4") are named from the episode paused on Trakt, or dropped once a played episode has its own card.
   - *Needs:* a Trakt API app (client id; apps made before October 2026 also have a secret), a TMDB API key, sign-in per profile with Trakt's device code (trakt.tv/activate). Nothing leaves the TV until a profile signs in. Up next can then come from Trakt instead of TVmaze (see Next ideas).
   - *Sending to Trakt (built 6 December):* per profile, off by default (Settings › Library › "Send what X watches"). Ridge's media listener passes each playback update from BBC iPlayer, Disney+ and Prime Video to `data/Scrobbler.kt`, which sends Trakt's `/scrobble/start`, `pause` and `stop` (stop from 90%, which Trakt marks watched). Only confident matches: iPlayer's "Series 1: Episode 4" subtitle gives show, season and episode; Disney+ sends the show and the episode's name, matched only when exactly one episode has that name; films by exact title with year or running time. Prime sends only a content id and no running time: its page gives the title, film or episode, season, episode number and running time (`media/PrimeTitles.kt`). Stremio is left out (it scrobbles itself). Settings lists the last titles marked watched, each with Undo (`/sync/history/remove`). Checked on the TV, 6 December: start accepted for a Disney+ film, an iPlayer episode and a Prime episode; marking watched at 90% not yet seen.
2. **Small fixes found on the TV, 2 December (done 5 December):** typing a name added to the old one (TV keyboards take a pre-filled word as the one being typed, so the field now starts empty with the old text greyed behind it; OK with nothing typed keeps it), and the first Right from Next stopped on Skip (Skip did the same as Next and is gone; Right goes straight into the step).
3. **A proper music widget** (agreed 1 December, for later). The Continue listening line isn't what the household wants: they want something like YouTube Music's phone widget, shown only after real listening. YouTube Music on Google TV has no widget of its own to host, no public API, and its media session sends songs without title or artist (the Data API has no "now playing" or history either). Plan:
   - *A music card in YouTube Music's style:* the app's real icon, the last song's cover, "Recently played · 20 min ago", how long you listened; OK opens YouTube Music. It appears only after at least a minute of music in the last few hours. Detect music by what YouTube sends (a YouTube session with no title but a cover means YouTube Music; videos always have a title), not by which icon opened it. Confirm that pattern with several songs and videos first, and clear the test entries from 1 December.
   - *Song names, opt-in:* while YouTube Music is open, Ridge's accessibility service reads the title and artist from its player screen, so the card can say "Disappears · John Maus". Off by default (Ridge would be reading another app's screen); check first that the player exposes the text.
   - Not doing: unofficial YouTube Music APIs (against YouTube's terms, fragile, need the account's cookies on the TV).

## Performance (checked on the Google TV Streamer, 1 December 2026)
- The TV's HDMI output was at 23.98 Hz (its default mode), so every menu, Ridge included, could only move 24 times a second. Setting the TV to a 60 Hz mode with "Match content frame rate" on fixes the judder everywhere; Ridge itself renders well within a frame (about 14 ms of GPU time).
- The focused dock app's glow was two blur mask filters, redrawn at 4K on every frame of the focus animation: issuing the draw took 15 ms a frame and moving along the dock ran at about 27 frames a second. It is now radial gradients with the same fall-off (6 December): 6 ms, dropped frames 16% to 10%, worst frames 150 ms to 69 ms. The dock's frosted glass and shadow cost little. Measure with `dumpsys gfxinfo app.ridge.launcher framestats` while moving along the dock.
- Moving along the dock used to recompose the whole home screen, which also rebuilt the dock and lost focus (the "stuck on the last apps" bug). The selection is now read only by the hint and the shelf.
- Weather effects draw in their own layers, app icons are cached between visits to Home, and card pictures are cached in memory.

## Style (Settings, Style)
- **Accent:** Signal red (default), Amber, Lime, Mint, Sky, Violet, White. It colours focus rings, the gear's ring, the sun, the location dot, progress bars and badges, and changes live.
- **Clock:** Dot matrix (Doto 900), Tall (Big Shoulders Display 700), Thin (Jost 200), Wide (Orbitron 500). Each is scaled and nudged so its digits match Doto's height and position, so photo cut-outs stay aligned (values in `CLOCK_FACES`, Theme.kt).
- **App icons:** Original (the app's own icon in the round mask: adaptive and full square icons fill it, an icon with its own shape and see-through corners is shrunk a little so its corners aren't cut, a round one is left as it is), Glyph (white line icon on dark glass), Dot (the line icon on a 19 x 19 dot grid), Colour (the line icon in the app's own colour on dark glass) and On colour (a white line icon on a disc of the app's colour). Focused icons turn dark on off-white, except On colour, which keeps its disc and relies on the focus ring.
  - The line icons come from [Lawnicons](https://github.com/LawnchairLauncher/lawnicons) (Apache 2.0), packed by `tools/lawnicons.py` into `assets/lawnicons.txt` (package name to icon, plus each icon's paths, about 1.6 MB in the APK) and drawn by Ridge. TV editions with different package names (Prime Video, Netflix, Rakuten TV, TV settings and others) are mapped in the script. Re-run it on a newer Lawnicons checkout to pick up new icons.
  - Apps Lawnicons doesn't cover (on the household's TV: My5, OSN+, YouTube Music) fall back to a silhouette Ridge extracts from the app's own icon (its background colour sampled just inside the edge, every pixel kept in proportion to how different it is).
  - The app's colour is the biggest group of saturated hues in its real icon, with saturation and brightness held in a band so every app looks equally bright; black and white logos stay neutral.
  - On colour uses [minimal-tv-icons](https://github.com/Mortisshadow/minimal-tv-icons) (MIT, Apple TV style tiles) where the pack has the app: `tools/tv_icons.py` lifts each logo off its 16:9 tile, refits it inside the circle over the tile's own gradient and writes `assets/tvicons` (27 icons, about 370 KB) with a package map. Apps the pack lacks (Channel 4, ITVX on the household's dock) keep the Lawnicons-on-colour disc.
- **Clock shadow:** a faint lift (22% black, 16 px blur, 2 px down) so white digits read on bright sky without a dark halo.
- **Photo cut-outs** follow a skyline: in each column everything below the top of solid scenery is in front of the clock, smoothed and drawn with a crisp anti-aliased edge, with about 30% of the bottom row of digits covered. "Clock behind scenery" (on by default) can turn it off.

## Next ideas (from the household, 30 November 2026)
- **Trakt.tv as the household library.** The household already scrobbles Stremio to Trakt. Idea: sign in once per profile with Trakt's device code flow (the TV shows a short code; you enter it at trakt.tv/activate on a phone), then use Trakt for:
  - *Up next* from Trakt's own progress (`/sync/playback` for paused items, `/users/me/watched/shows` plus `/shows/{id}/progress/watched` for the next episode), replacing the TVmaze lookups for anyone signed in. TVmaze stays as the fallback for profiles without Trakt.
  - *History from before Ridge*: everything Stremio scrobbled shows up straight away, not only what Ridge saw.
  - *Watchlist* as an optional shelf row ("Watchlist") with posters, opening the show in the app that has it where known (Stremio by IMDb id).
  - *Scrobbling* what Ridge records from other apps back to Trakt: built for iPlayer, Disney+ and Prime Video (see To do next, 1). YouTube is left out (mostly not films or episodes).
  Artwork comes from TMDB ids that Trakt returns (needs a free TMDB key) or stays with the apps' own art. Needs a Trakt API app (client id and secret) registered for Ridge; tokens stored per profile in DataStore and refreshed. Privacy: nothing leaves the TV for a profile until it signs in.
- Gemini button: moved to Out of scope (the remote's mic button already does this, and listens straight away).

## Releases
- Release builds are signed with Ridge's own key (`CN=Ridge TV Launcher`), kept outside the repo; `keystore.properties` (git-ignored) says where it is. Keep a backup of the key and that file: without them, updates can't install over existing copies.
- A build signed with a different key (the earlier debug-signed builds) can't be updated in place: uninstall it first (settings and history go with it).
- The README's install links expect each GitHub release to carry `Ridge.apk`, `Ridge-Setup-Windows.zip` and `Ridge-Setup-Mac-Linux.zip`; `dist/` (git-ignored) holds the latest local build and `tools/setup/package.py` makes the zips.
- **Ridge Setup** (`tools/setup/`, from version 1.1.0): downloads Google's platform tools and the latest `Ridge.apk`, pairs with the TV over Wi-Fi (the TV's "Pair device with pairing code"), installs Ridge (offering to uninstall a differently signed copy), grants media access (`allow_listener`), switches on the Ridge Home button accessibility service, tries the HOME role, grants `WRITE_SECURE_SETTINGS` and opens Ridge. `--check` / `-Check` only downloads.
- With `WRITE_SECURE_SETTINGS`, Ridge keeps its Home button helper and media access on by itself (`SelfSetup`, every time it comes to the front). Android switches an app's accessibility service off when the app is force-stopped, so this repair matters. Whether the Home button opens Ridge is Ridge's own choice: Settings › TV settings › On or Off (the walkthrough shows the same switch), so Off sticks. Without the permission the walkthrough and Settings link to the TV's accessibility page instead.
- On TVs that have a notification access page, the walkthrough and Settings › Keep watching show an Open button for it. The Google TV Streamer has one (`com.android.tv.settings.privacy.NotificationAccessActivity`, reached with `ACTION_NOTIFICATION_LISTENER_SETTINGS`; the per-app detail page doesn't exist there).
- **Tested on the Google TV Streamer, 2 December 2026:** Ridge Setup for Windows end to end (pairing, replacing the debug-signed copy, all grants, HOME role). Cold start to first frame about 0.9 s (three runs; it was about 4 s blank). The walkthrough set up profiles, the location, the dock and the Home button, and picked up media access as granted. A fresh install's dock now prefers known watching apps (Netflix, YouTube, Disney+, Prime Video, Stremio, iPlayer, ITVX, Channel 4 and others) over settings, stores and galleries, and Home starts on the dock when the walkthrough finishes.

## Out of scope for v1
Search, more than 5 profiles, a different dock or wallpaper per profile, profile PINs, animated wallpapers, a Gemini or Assistant button (the remote's mic button does it better).
