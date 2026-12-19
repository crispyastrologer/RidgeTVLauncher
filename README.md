# Ridge

A calm home screen for Google TV and Android TV. A big clock tucked behind a landscape that follows the weather outside, round app icons, and a Keep watching shelf one press down. Up to five profiles, each with their own history.

![Ridge: a sunrise photo wallpaper with the dot-matrix clock, the weather and the dock](design/screens/readme-home.jpg)

## What it does
- **A dot-matrix clock**, big and quiet, tucked behind the scenery: a snowy ridge, a desert mesa and sea cliffs sit in front of its digits. Tall, thin and wide faces are there too.
- **Wallpapers that follow the day and the weather.** Four drawn scenes of quiet outposts (Outpost, Observatory, Coast, City), each at dawn, day, sunset and night, each with a red beacon, gently moving: twinkling stars, light shimmering on the water, glowing lights, now and then a few birds. They can be the TV's screensaver too. Or 89 photos that change with the time of day and the weather, or a plain colour. Rain, snow, mist and storms from the live forecast fall over them.
- **A dock of up to ten apps.** Choose them in Settings. Press Right past the last app for every app on the TV.
- **Suggestions from your apps.** Select an app on the dock and press Down: after what you were watching, the app's own suggestions and continue-watching rows (from the rows apps post to Android TV; Netflix shares part-watched shows this way).
- **Keep watching.** Press Down from the dock: what you were watching, newest first, with a picture and how much is left. Select an app first to see only that app. When you finish an episode, an "Up next" card for the next one appears.
- **Library (Trakt).** Press Left on the first dock app: Keep watching as on trakt.tv (what you paused, with how far in, and the next episode of each show you're watching, as wide cards), then your watchlist and lists as posters. OK on one shows which of your apps carry it in your country; Stremio opens the exact film or episode. Each profile connects its own Trakt account with a code at trakt.tv/activate, and can switch on sending what it watches in BBC iPlayer, Disney+ and Prime Video to Trakt (Settings › Library; only confident matches are sent, and each can be undone).
- **Profiles.** Up to five, each with their own Keep watching.
- **Style.** Accent colour, four clock faces, and app icons as the originals or in matching line, dot and colour styles.
- **Remote first.** Everything works with the arrows, OK and Back.

![The four drawn scenes: Outpost at dawn, Observatory by day, Coast at sunset and City at night](design/screens/readme-scenes.jpg)

![A misty valley photo, with the mountain in front of the clock](design/screens/readme-photo-mist.jpg)

![Settings, Wallpaper: the scenes, solid colours, weather effects and how often photos change](design/screens/readme-settings-wallpaper.jpg)

![Choose photos: every photo by time of day; OK puts one in or out of the rotation](design/screens/readme-choose-photos.jpg)

## Install on your TV
You need a Google TV or Android TV running Android 11 or newer (Chromecast with Google TV, Google TV Streamer, most smart TVs with Google TV).

### The easy way: Ridge Setup, from a computer
Ridge Setup installs Ridge over Wi-Fi and switches everything on for you: the Home button opens Ridge and Keep watching works straight away. It downloads Google's official Android tools and the latest Ridge by itself.

1. **Download Ridge Setup** on a computer that's on the same Wi-Fi as the TV:
   - Windows: [Ridge-Setup-Windows.zip](https://github.com/crispyastrologer/RidgeTVLauncher/releases/latest/download/Ridge-Setup-Windows.zip)
   - Mac or Linux: [Ridge-Setup-Mac-Linux.zip](https://github.com/crispyastrologer/RidgeTVLauncher/releases/latest/download/Ridge-Setup-Mac-Linux.zip)
2. **Unzip it and open Ridge Setup:** on Windows double-click `Ridge Setup.bat` (if Windows warns you, choose More info › Run anyway); on a Mac, right-click `Ridge Setup.command` › Open (only the first time); on Linux run `bash ridge-setup.sh`.
3. **On the TV**, as Ridge Setup asks:
   - Settings › System › About: press OK on **Android TV OS build** seven times (this turns on Developer options).
   - Settings › System › Developer options › **Wireless debugging** › On, then **Pair device with pairing code**.
4. **Type the address and the 6-digit code** the TV shows into Ridge Setup. It pairs, installs Ridge, switches on the Home button and Keep watching, and opens Ridge. A short walkthrough on the TV sets up profiles, your location and the dock.

You can switch Wireless debugging off again afterwards. When a newer Ridge is out, a dot appears on the settings gear; to update, run Ridge Setup again.

### Without a computer
1. On the TV, install **Downloader** (by AFTVnews) from the Play Store, then switch it on under Settings › Apps › Security & restrictions › Unknown sources. (No such menu? Turn on Developer options as above first.)
2. Open Downloader and enter this address, then press **Install**:
   ```
   https://github.com/crispyastrologer/RidgeTVLauncher/releases/latest/download/Ridge.apk
   ```
3. Open Ridge from your apps. The walkthrough takes you to the one switch the Home button needs: Settings › System › Accessibility › **Ridge Home button** › On. (It only notices when Google TV's home screen opens; it reads nothing on screen.)
4. Keep watching needs notification access. On TVs that have that page (the Google TV Streamer does, under Settings › Privacy), Ridge shows an **Open** button in the walkthrough and in Settings › Keep watching: switch Ridge on there. Otherwise run Ridge Setup from a computer once (above), or give it by hand with [adb](https://developer.android.com/tools/releases/platform-tools):
   ```
   adb shell cmd notification allow_listener app.ridge.launcher/app.ridge.launcher.media.MediaListener
   adb shell pm grant app.ridge.launcher android.permission.READ_TV_LISTINGS
   ```
   The second line lets Ridge show what apps suggest and their own continue-watching rows (Ridge Setup does both).
5. **The remote's favourites button** (the Google Home panel, or an app you chose) stops working once Ridge is the home screen: Android blocks Google TV's own home, which handles that button, from opening anything in the background. Ridge Setup fixes it; by hand:
   ```
   adb shell appops set com.google.android.apps.tv.launcherx SYSTEM_ALERT_WINDOW allow
   ```
   This lets Google TV's home open screens again, as it could while it was the home screen. To undo it, put `default` in place of `allow`.

### Updating
Run Ridge Setup again, or download the new version with Downloader and install it over the old one. Your settings and history stay. (Copies of Ridge built from source before version 1.0.0 were signed differently: those need uninstalling first, and Ridge Setup offers to do that.)

### Going back to Google TV's home
In Ridge: Settings › TV settings › Home button opens Ridge › Off (after Ridge Setup), or switch off Settings › System › Accessibility › Ridge Home button, or uninstall Ridge (Settings › Apps › Ridge › Uninstall). Google TV's own home is never changed or disabled, so it's always there to go back to.

## How well each app works with Keep watching
Ridge can only show what each app reports while it plays:

| App | What Ridge gets |
|---|---|
| Stremio, Disney+, YouTube, BBC iPlayer | Title, episode, picture and progress |
| Prime Video | Title and picture (looked up on Prime Video's site from the id it sends) |
| Netflix, Channel 4, ITVX | Nothing: a card that just reopens the app |
| YouTube Music | No song names; a "Continue listening" line under the clock with the cover |

Other apps that publish a media session usually work too. Settings › Keep watching lets you hide apps from the shelf, pause recording, or clear a profile's history. Long-press OK on a card to remove it.

## Privacy
- Everything Ridge records stays on the TV. There are no Ridge accounts and no analytics.
- Ridge contacts: **Open-Meteo** for the weather (the location you pick), **TVmaze** for the next episode and missing episode pictures (the show's title only), and **Prime Video's website** for titles (the content id Prime sends), and **TMDB** for a picture when an app sends a film without one (the film's title only; Disney+ does this). Only for a profile that connects Trakt: **Trakt** (its watchlist, lists and progress; what you watch in iPlayer, Disney+ and Prime Video is sent only if you switch that on for the profile) and **TMDB** (posters and where to watch, by TMDB id). Nothing else.

## Credits
- Weather: [Open-Meteo](https://open-meteo.com) (CC BY 4.0). Episode data: [TVmaze](https://www.tvmaze.com) (CC BY-SA 4.0).
- Library: [Trakt](https://trakt.tv) for lists and progress; posters and where to watch from [TMDB](https://www.themoviedb.org) (watch providers by JustWatch). This product uses the TMDB API but is not endorsed or certified by TMDB.
- Scenes: made for Ridge with Google's Gemini image model (`tools/scene_gen.py`).
- Photos: 84 photos from Wikimedia Commons and five scenes from [couch-tv](https://github.com/Seagey/couch-tv), credited one by one in [docs/PHOTO-CREDITS.md](docs/PHOTO-CREDITS.md) and in Settings › Wallpaper.
- Line icons: [Lawnicons](https://github.com/LawnchairLauncher/lawnicons) by the Lawnchair team and contributors (Apache License 2.0).
- Colour icons: [minimal-tv-icons](https://github.com/Mortisshadow/minimal-tv-icons) by Mortisshadow (MIT License). App logos belong to their owners.
- Fonts: [Doto](https://fonts.google.com/specimen/Doto), [Big Shoulders Display](https://fonts.google.com/specimen/Big+Shoulders+Display), [Jost](https://fonts.google.com/specimen/Jost), [Orbitron](https://fonts.google.com/specimen/Orbitron), [Inter](https://rsms.me/inter/) and [Space Mono](https://fonts.google.com/specimen/Space+Mono), all under the SIL Open Font License.
- Ridge is not affiliated with Google, YouTube or any of the apps it works with.

## Licence
Ridge's code is under the [MIT License](LICENSE). The photos, icons and fonts it bundles keep their own licences, listed under Credits.

## For developers
Kotlin and Jetpack Compose, minSdk 30. Build with JDK 17 and the Android SDK:

```
./gradlew assembleRelease
```

The Library needs your own free API keys, also in `keystore.properties` (without them the Library is simply hidden):

```
traktClientId=…        # trakt.tv/oauth/applications, redirect URI urn:ietf:wg:oauth:2.0:oob
                       # (Trakt apps made before October 2026 also have a secret: traktClientSecret=…)
tmdbKey=…              # themoviedb.org, Settings › API (the v3 key)
```

The APK lands in `app/build/outputs/apk/release/`. Release builds are signed with the key described in a git-ignored `keystore.properties`; without that file they're signed with your debug key, which is fine for your own TV (it won't install over the published release, so uninstall that first).

- `docs/SPEC.md`: how everything behaves, per-app findings and the to-do list.
- `docs/DESIGN.md` and `design/mockup.html`: the visual language and the original design (open the mockup in a browser; arrows, Enter and Esc act as the remote).
- `tools/readme_shots.py`: renders the pictures in this README from the app's own assets (scenes, photos, masks, fonts, icons).
- `tools/scene_gen.py`, `tools/scene_prep.py`: make the scene pictures with Gemini (needs a key with billing), then crop them into the app with their cut-outs and the spots that move.
- `tools/lawnicons.py`, `tools/tv_icons.py`, `tools/photo_masks.py`: generate the icons and photo masks.
- `tools/setup/`: Ridge Setup (`ridge-setup.ps1` for Windows, `ridge-setup.sh` for Mac and Linux); `package.py` builds the zips attached to each release, next to `Ridge.apk`.

The project was built with [Claude Code](https://claude.com/claude-code); `CLAUDE.md` holds its working notes if you want to continue it the same way.
