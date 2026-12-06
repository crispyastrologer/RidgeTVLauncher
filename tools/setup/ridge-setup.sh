#!/bin/bash
# Ridge Setup for Mac and Linux: installs Ridge on a Google TV / Android TV over Wi-Fi and switches on the
# Home button and Keep watching, so nothing has to be set up on the TV afterwards.
#
# It downloads Google's official Android platform tools (adb) and the latest Ridge.apk from GitHub into
# ~/.ridge-setup, pairs with the TV using the code the TV shows, then installs Ridge, grants Keep watching's
# media access, switches on "Ridge Home button" and grants WRITE_SECURE_SETTINGS (so Ridge can switch those
# back on by itself after a reinstall).
# On a Mac, double-click "Ridge Setup.command" (first time: right-click > Open). `--check` only downloads
# and checks the tools (no TV needed).

set -u
PACKAGE=app.ridge.launcher
LISTENER=$PACKAGE/app.ridge.launcher.media.MediaListener
HOMEWATCH=$PACKAGE/app.ridge.launcher.home.HomeWatch
APK_URL=https://github.com/crispyastrologer/RidgeTVLauncher/releases/latest/download/Ridge.apk
WORK="$HOME/.ridge-setup"

case "$(uname -s)" in
  Darwin) TOOLS_URL=https://dl.google.com/android/repository/platform-tools-latest-darwin.zip ;;
  Linux) TOOLS_URL=https://dl.google.com/android/repository/platform-tools-latest-linux.zip ;;
  *) echo "Ridge Setup runs on Mac and Linux; on Windows use Ridge Setup.bat."; exit 1 ;;
esac

say() { echo "$@"; }
step() { echo; echo "== $*"; }
fail() { echo; echo "$*"; read -r -p "Press Enter to close " _; exit 1; }

mkdir -p "$WORK"

step "Getting the tools"
ADB="$WORK/platform-tools/adb"
if [ ! -x "$ADB" ]; then
  say "Downloading Google's Android platform tools (about 7 MB)..."
  curl -fsSL "$TOOLS_URL" -o "$WORK/platform-tools.zip" || fail "Could not download the Android platform tools. Check the internet connection."
  unzip -q -o "$WORK/platform-tools.zip" -d "$WORK" && rm -f "$WORK/platform-tools.zip"
  chmod +x "$WORK/platform-tools/adb" 2>/dev/null
fi
[ -x "$ADB" ] || fail "Could not get the Android platform tools."
say "adb: $("$ADB" version | head -1)"

say "Downloading the latest Ridge..."
APK="$WORK/Ridge.apk"
curl -fsSL "$APK_URL" -o "$APK" || fail "Could not download Ridge. Try again in a minute."
[ "$(head -c 2 "$APK")" = "PK" ] || fail "The Ridge download looks wrong. Try again in a minute."
say "Ridge.apk: $(du -h "$APK" | cut -f1)"

if [ "${1:-}" = "--check" ]; then echo; say "Check passed: tools and Ridge downloaded. Nothing was sent to a TV."; exit 0; fi

step "On the TV"
say '1. Settings > System > About: press OK on "Android TV OS build" seven times (this turns on Developer options).'
say '2. Settings > System > Developer options > Wireless debugging: switch it on.'
say '3. Still there, choose "Pair device with pairing code". Keep that screen open.'
say '   This computer must be on the same Wi-Fi as the TV.'
echo
read -r -p "IP address & port on the pairing screen (for example 192.168.1.50:37000): " PAIR
read -r -p "Wi-Fi pairing code (6 digits): " CODE
PAIR=$(echo "$PAIR" | tr -d '[:space:]'); CODE=$(echo "$CODE" | tr -d '[:space:]')

step "Pairing"
# A used or mistyped code can leave adb waiting forever, so give pairing 30 seconds.
"$ADB" pair "$PAIR" "$CODE" > "$WORK/pair.txt" 2>&1 &
PID=$!
for _ in $(seq 30); do kill -0 "$PID" 2>/dev/null || break; sleep 1; done
if kill -0 "$PID" 2>/dev/null; then kill "$PID"; fail "Pairing timed out. On the TV, close the pairing screen and open it again (each code works once), then run Ridge Setup again with the new address and code."; fi
OUT=$(cat "$WORK/pair.txt")
echo "$OUT" | grep -q "Successfully paired" || fail "Pairing didn't work:
$OUT
Check the address and code (the code changes each time the pairing screen opens) and run Ridge Setup again."
say "Paired."

step "Connecting"
IP=${PAIR%%:*}
SERIAL=""
for _ in 1 2 3 4 5 6 7 8 9 10; do
  # After pairing, the TV announces its connect address on the network; adb usually connects by itself.
  SERIAL=$("$ADB" devices | awk -v ip="$IP" '$2=="device" && (index($1, ip) || $1 ~ /^adb-/) {print $1; exit}')
  [ -n "$SERIAL" ] && break
  ADDR=$("$ADB" mdns services 2>/dev/null | grep _adb-tls-connect | grep -o "$IP:[0-9]*" | head -1)
  [ -n "$ADDR" ] && "$ADB" connect "$ADDR" >/dev/null 2>&1
  sleep 1
done
if [ -z "$SERIAL" ]; then
  say "The TV didn't connect by itself."
  read -r -p "IP address & port on the Wireless debugging screen itself (not the pairing one): " CONN
  CONN=$(echo "$CONN" | tr -d '[:space:]')
  OUT=$("$ADB" connect "$CONN" 2>&1)
  echo "$OUT" | grep -q "connected to" || fail "Couldn't connect:
$OUT"
  SERIAL=$CONN
fi
say "Connected to $SERIAL."
tv() { "$ADB" -s "$SERIAL" "$@" 2>&1; }

step "Installing Ridge"
OUT=$(tv install -r "$APK")
if echo "$OUT" | grep -qE "INSTALL_FAILED_UPDATE_INCOMPATIBLE|signatures do not match"; then
  say "An older Ridge is installed that was signed differently, so it can't be updated in place."
  read -r -p "Uninstall it first? Its settings and history will be lost (y/n): " YES
  case "$YES" in y|Y|yes|Yes) ;; *) fail "Stopped. Nothing else was changed." ;; esac
  tv uninstall "$PACKAGE" >/dev/null
  OUT=$(tv install "$APK")
fi
echo "$OUT" | grep -q Success || fail "Install failed:
$OUT"
say "Installed."

step "Switching on the Home button and Keep watching"
tv shell pm grant "$PACKAGE" android.permission.WRITE_SECURE_SETTINGS >/dev/null
tv shell pm grant "$PACKAGE" android.permission.READ_TV_LISTINGS >/dev/null   # apps' own rows (suggestions, continue watching)
tv shell cmd notification allow_listener "$LISTENER" >/dev/null
SERVICES=$(tv shell settings get secure enabled_accessibility_services | tr -d '\r\n')
[ "$SERVICES" = "null" ] && SERVICES=""
case ":$SERVICES:" in
  *":$HOMEWATCH:"*) ;;
  *) tv shell settings put secure enabled_accessibility_services "${SERVICES:+$SERVICES:}$HOMEWATCH" >/dev/null ;;
esac
tv shell settings put secure accessibility_enabled 1 >/dev/null
tv shell cmd role add-role-holder android.app.role.HOME "$PACKAGE" >/dev/null   # not every TV allows this; Ridge Home button covers it
# Google TV's own home handles the remote's favourites button (the Google Home panel, an app). Once it isn't the
# home screen Android blocks it from opening anything; this lets it open screens from the background again.
tv shell appops set com.google.android.apps.tv.launcherx SYSTEM_ALERT_WINDOW allow >/dev/null 2>&1 || true
tv shell am start -n "$PACKAGE/.HomeActivity" >/dev/null

"$ADB" disconnect "$SERIAL" >/dev/null 2>&1
step "Done"
say "Ridge is open on the TV, the Home button opens it and Keep watching is on."
say "You can switch Wireless debugging off again (Settings > System > Developer options)."
say "To go back to Google TV's home: Settings > System > Accessibility > Ridge Home button > Off, or uninstall Ridge."
read -r -p "Press Enter to close " _
