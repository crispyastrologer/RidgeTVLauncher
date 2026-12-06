# Ridge Setup for Windows: installs Ridge on a Google TV / Android TV over Wi-Fi and switches on the
# Home button and Keep watching, so nothing has to be set up on the TV afterwards.
#
# It downloads Google's official Android platform tools (adb) and the latest Ridge.apk from GitHub into
# %LOCALAPPDATA%\RidgeSetup, pairs with the TV using the code the TV shows, then:
#   - installs (or updates) Ridge
#   - grants Keep watching's media access (notification listener)
#   - switches on "Ridge Home button" (accessibility) and makes Ridge the home app where the TV allows it
#   - grants WRITE_SECURE_SETTINGS, so Ridge can switch those back on by itself after a reinstall
# Run it by double-clicking "Ridge Setup.bat". `-Check` only downloads and checks the tools (no TV needed).
# For developers: `-Apk <file>` installs a local build instead of the latest release; `-PairAddress`, `-PairCode`
# and `-Yes` (uninstall a differently signed copy without asking) answer the questions up front.

param([switch]$Check, [string]$Apk, [string]$PairAddress, [string]$PairCode, [switch]$Yes)

$ErrorActionPreference = 'Stop'
$ProgressPreference = 'SilentlyContinue'
[Net.ServicePointManager]::SecurityProtocol = [Net.SecurityProtocolType]::Tls12

$Package = 'app.ridge.launcher'
$Listener = "$Package/app.ridge.launcher.media.MediaListener"
$HomeWatch = "$Package/app.ridge.launcher.home.HomeWatch"
$ApkUrl = 'https://github.com/crispyastrologer/RidgeTVLauncher/releases/latest/download/Ridge.apk'
$ToolsUrl = 'https://dl.google.com/android/repository/platform-tools-latest-windows.zip'
$Work = Join-Path $env:LOCALAPPDATA 'RidgeSetup'

function Say($text) { Write-Host $text }
function Step($text) { Write-Host ''; Write-Host "== $text" -ForegroundColor Cyan }
function Fail($text) { Write-Host ''; Write-Host $text -ForegroundColor Red; Read-Host 'Press Enter to close'; exit 1 }

New-Item -ItemType Directory -Force -Path $Work | Out-Null

Step 'Getting the tools'
$adb = Join-Path $Work 'platform-tools\adb.exe'
if (-not (Test-Path $adb)) {
    Say 'Downloading Google''s Android platform tools (about 7 MB)...'
    $zip = Join-Path $Work 'platform-tools.zip'
    Invoke-WebRequest -Uri $ToolsUrl -OutFile $zip -UseBasicParsing
    Expand-Archive -Path $zip -DestinationPath $Work -Force
    Remove-Item $zip
}
if (-not (Test-Path $adb)) { Fail 'Could not get the Android platform tools. Check the internet connection and try again.' }
Say ('adb: ' + ((& $adb version | Select-Object -First 1) -join ''))

if ($Apk) {
    $apk = (Resolve-Path $Apk).Path
    Say "Using $apk"
} else {
    Say 'Downloading the latest Ridge...'
    $apk = Join-Path $Work 'Ridge.apk'
    Invoke-WebRequest -Uri $ApkUrl -OutFile $apk -UseBasicParsing
}
$head = [IO.File]::ReadAllBytes($apk)[0..1]
if ($head[0] -ne 0x50 -or $head[1] -ne 0x4B) { Fail 'The Ridge download looks wrong. Try again in a minute.' }
Say ('Ridge.apk: {0:N1} MB' -f ((Get-Item $apk).Length / 1MB))

if ($Check) { Say ''; Say 'Check passed: tools and Ridge downloaded. Nothing was sent to a TV.'; exit 0 }

# From here on adb's own messages decide what happens: Windows PowerShell would otherwise stop at the first
# thing adb prints on its error stream (for example an install refused because of a different signature).
$ErrorActionPreference = 'Continue'

Step 'On the TV'
Say '1. Settings > System > About: press OK on "Android TV OS build" seven times (this turns on Developer options).'
Say '2. Settings > System > Developer options > Wireless debugging: switch it on.'
Say '3. Still there, choose "Pair device with pairing code". Keep that screen open.'
Say '   This computer must be on the same Wi-Fi as the TV.'
Say ''
$pairAddr = if ($PairAddress) { $PairAddress } else { (Read-Host 'IP address & port on the pairing screen (for example 192.168.1.50:37000)').Trim() }
$code = if ($PairCode) { $PairCode } else { (Read-Host 'Wi-Fi pairing code (6 digits)').Trim() }

Step 'Pairing'
# A used or mistyped code can leave adb waiting forever, so give pairing 30 seconds.
$log = Join-Path $Work 'pair.txt'
$p = Start-Process -FilePath $adb -ArgumentList @('pair', $pairAddr, $code) -NoNewWindow -PassThru -RedirectStandardOutput $log -RedirectStandardError "$log.err"
if (-not $p.WaitForExit(30000)) { $p.Kill(); Fail "Pairing timed out. On the TV, close the pairing screen and open it again (each code works once), then run Ridge Setup again with the new address and code." }
$out = (Get-Content $log -Raw) + (Get-Content "$log.err" -Raw)
if ($out -notmatch 'Successfully paired') { Fail ("Pairing didn't work:`n$out`nCheck the address and code (the code changes each time the pairing screen opens) and run Ridge Setup again.") }
Say 'Paired.'

Step 'Connecting'
$ip = $pairAddr.Split(':')[0]
$serial = $null
for ($i = 0; $i -lt 10 -and -not $serial; $i++) {
    # After pairing, the TV announces its connect address on the network; adb usually connects by itself.
    $serial = (& $adb devices 2>$null | Select-String "^(\S*$([regex]::Escape($ip))\S*|adb-\S+)\s+device$" | Select-Object -First 1)
    if ($serial) { $serial = ($serial.Line -split '\s+')[0]; break }
    $svc = & $adb mdns services 2>$null | Select-String '_adb-tls-connect' | Select-String ([regex]::Escape($ip))
    if ($svc) {
        $addr = ($svc.Line -split '\s+') | Where-Object { $_ -match '^\d+\.\d+\.\d+\.\d+:\d+$' } | Select-Object -First 1
        if ($addr) { & $adb connect $addr | Out-Null }
    }
    Start-Sleep -Seconds 1
}
if (-not $serial) {
    Say 'The TV didn''t connect by itself.'
    $connAddr = (Read-Host 'IP address & port on the Wireless debugging screen itself (not the pairing one)').Trim()
    $out = & $adb connect $connAddr 2>&1 | Out-String
    if ($out -notmatch 'connected to') { Fail ("Couldn't connect:`n$out") }
    $serial = $connAddr
}
Say "Connected to $serial."
function Tv { & $adb -s $serial @args 2>&1 | Out-String }

Step 'Installing Ridge'
$out = Tv install -r $apk
if ($out -match 'INSTALL_FAILED_UPDATE_INCOMPATIBLE|signatures do not match') {
    Say 'An older Ridge is installed that was signed differently, so it can''t be updated in place.'
    # (PowerShell names ignore case, so the answer can't be called $yes next to the -Yes switch.)
    $answer = if ($Yes) { 'y' } else { Read-Host 'Uninstall it first? Its settings and history will be lost (y/n)' }
    if ($answer -notmatch '^[yY]') { Fail 'Stopped. Nothing else was changed.' }
    Tv uninstall $Package | Out-Null
    $out = Tv install $apk
}
if ($out -notmatch 'Success') { Fail ("Install failed:`n$out") }
Say 'Installed.'

Step 'Switching on the Home button and Keep watching'
Tv shell pm grant $Package android.permission.WRITE_SECURE_SETTINGS | Out-Null
Tv shell pm grant $Package android.permission.READ_TV_LISTINGS | Out-Null   # apps' own rows (suggestions, continue watching)
Tv shell cmd notification allow_listener $Listener | Out-Null
$services = (Tv shell settings get secure enabled_accessibility_services).Trim()
if ($services -eq 'null') { $services = '' }
if ($services -notmatch [regex]::Escape($HomeWatch)) {
    $services = (@($services -split ':' | Where-Object { $_ }) + $HomeWatch) -join ':'
    Tv shell settings put secure enabled_accessibility_services "$services" | Out-Null
}
Tv shell settings put secure accessibility_enabled 1 | Out-Null
Tv shell cmd role add-role-holder android.app.role.HOME $Package | Out-Null   # not every TV allows this; Ridge Home button covers it
# Google TV's own home handles the remote's favourites button (the Google Home panel, an app). Once it isn't the
# home screen Android blocks it from opening anything; this lets it open screens from the background again.
Tv shell appops set com.google.android.apps.tv.launcherx SYSTEM_ALERT_WINDOW allow 2>$null | Out-Null
Tv shell am start -n "$Package/.HomeActivity" | Out-Null

& $adb disconnect $serial | Out-Null
Step 'Done'
Say 'Ridge is open on the TV, the Home button opens it and Keep watching is on.'
Say 'You can switch Wireless debugging off again (Settings > System > Developer options).'
Say 'To go back to Google TV''s home: Settings > System > Accessibility > Ridge Home button > Off, or uninstall Ridge.'
if (-not $PairCode) { Read-Host 'Press Enter to close' }
