<#
.SYNOPSIS
  Ridge on your TV, with a way back.

.DESCRIPTION
  connect <address>  Connect to the TV over Wi-Fi (Developer options must be on).
  pair <addr:port> <code>  Pair once with a TV that uses Wireless debugging (Android 11+).
  snapshot           Save how the TV is set up now: home app, disabled apps, accessibility and
                     notification access. Changes nothing. Saved in tv-backup\ (not committed).
  install            Install or update Ridge APK. Refuses until a snapshot exists.
  open               Open Ridge on the TV.
  status             Show the TV's current setup next to the latest snapshot.
  restore            Put the TV back exactly as the latest snapshot: removes Ridge,
                     switches apps back on or off, restores accessibility and notification access,
                     gives the Home role back, then presses Home. Add -KeepApp to keep the app.

.EXAMPLE
  .\tools\tv.ps1 connect 192.168.1.50
  .\tools\tv.ps1 snapshot
  .\tools\tv.ps1 install
  .\tools\tv.ps1 restore
#>
param(
    [Parameter(Position = 0)]
    [ValidateSet('connect', 'pair', 'snapshot', 'install', 'open', 'status', 'restore')]
    [string]$Command = 'status',
    [Parameter(Position = 1)]
    [string]$Address,
    [Parameter(Position = 2)]
    [string]$Code,
    [switch]$KeepApp,
    [switch]$Yes
)

# adb writes progress to stderr; failures are checked by exit code and thrown explicitly.
$ErrorActionPreference = 'Continue'
$Pkg = 'app.ridge.launcher'
$Root = Split-Path $PSScriptRoot -Parent
$BackupDir = Join-Path $Root 'tv-backup'
$TargetFile = Join-Path $BackupDir 'tv-address.txt'
$Apk = Join-Path $Root 'app\build\outputs\apk\debug\app-debug.apk'

$Adb = Join-Path $env:LOCALAPPDATA 'Android\Sdk\platform-tools\adb.exe'
if (-not (Test-Path $Adb)) {
    $found = Get-Command adb -ErrorAction SilentlyContinue
    if (-not $found) { throw 'adb not found. Install the Android SDK platform-tools first.' }
    $Adb = $found.Source
}
New-Item -ItemType Directory -Force $BackupDir | Out-Null

function Get-Target {
    if (-not (Test-Path $TargetFile)) { throw 'No TV yet. Run: .\tools\tv.ps1 connect <tv address>' }
    (Get-Content $TargetFile -Raw).Trim()
}

function Invoke-Adb([string[]]$AdbArgs, [switch]$AllowFail) {
    $target = Get-Target
    $out = & $Adb -s $target @AdbArgs 2>&1 | Out-String
    if ($LASTEXITCODE -ne 0 -and -not $AllowFail) { throw "adb $($AdbArgs -join ' ') failed: $out" }
    $out.Trim()
}

function Invoke-Shell([string]$Cmd, [switch]$AllowFail) { Invoke-Adb @('shell', $Cmd) -AllowFail:$AllowFail }

function Get-Lines([string]$Text) { @($Text -split "`r?`n" | ForEach-Object { $_.Trim() } | Where-Object { $_ }) }

function Get-TvState {
    $packages = Get-Lines (Invoke-Shell 'pm list packages') | ForEach-Object { $_ -replace '^package:', '' }
    [ordered]@{
        taken                 = (Get-Date).ToString('yyyy-MM-dd HH:mm:ss')
        model                 = Invoke-Shell 'getprop ro.product.model'
        android               = Invoke-Shell 'getprop ro.build.version.release'
        homeActivity          = (Get-Lines (Invoke-Shell 'cmd package resolve-activity --brief -a android.intent.action.MAIN -c android.intent.category.HOME' -AllowFail)) | Select-Object -Last 1
        homeRoleHolders       = @(Get-Lines (Invoke-Shell 'cmd role get-role-holders android.app.role.HOME' -AllowFail))
        accessibilityEnabled  = Invoke-Shell 'settings get secure accessibility_enabled'
        accessibilityServices = Invoke-Shell 'settings get secure enabled_accessibility_services'
        notificationListeners = Invoke-Shell 'settings get secure enabled_notification_listeners'
        disabledPackages      = @(Get-Lines (Invoke-Shell 'pm list packages -d') | ForEach-Object { $_ -replace '^package:', '' })
        ridgeInstalled        = [bool]($packages -contains $Pkg)
        # Ridge Setup lets Google TV's home open screens from the background (the favourites button).
        launcherxOverlay      = ((Invoke-Shell 'appops get com.google.android.apps.tv.launcherx SYSTEM_ALERT_WINDOW' -AllowFail) -replace '^SYSTEM_ALERT_WINDOW:\s*([a-z_]+).*$', '$1').Trim()
    }
}

function Get-LatestSnapshot {
    $file = Get-ChildItem $BackupDir -Filter 'snapshot-*.json' -ErrorAction SilentlyContinue | Sort-Object Name | Select-Object -Last 1
    if (-not $file) { return $null }
    [pscustomobject]@{ File = $file.FullName; State = (Get-Content $file.FullName -Raw | ConvertFrom-Json) }
}

function Show-State($State, [string]$Title) {
    Write-Host "`n$Title" -ForegroundColor Cyan
    Write-Host "  TV:                     $($State.model), Android $($State.android)"
    Write-Host "  Home app:               $($State.homeActivity)"
    Write-Host "  Home role:              $(($State.homeRoleHolders) -join ', ')"
    Write-Host "  Accessibility services: $($State.accessibilityServices)"
    Write-Host "  Notification access:    $($State.notificationListeners)"
    Write-Host "  Disabled apps:          $(@($State.disabledPackages).Count)"
    Write-Host "  Google home overlay:    $(if ($State.launcherxOverlay) { $State.launcherxOverlay } else { 'not recorded' })"
    Write-Host "  Ridge:                 $(if ($State.ridgeInstalled) { 'installed' } else { 'not installed' })"
}

function Set-SecureSetting([string]$Key, [string]$Value) {
    if ($Value -eq 'null' -or [string]::IsNullOrEmpty($Value)) { Invoke-Shell "settings delete secure $Key" | Out-Null }
    else { Invoke-Shell "settings put secure $Key '$Value'" | Out-Null }
}

switch ($Command) {
    'connect' {
        if (-not $Address) { throw 'Give the TV address, for example: .\tools\tv.ps1 connect 192.168.1.50' }
        $target = if ($Address -match ':\d+$') { $Address } else { "${Address}:5555" }
        $out = & $Adb connect $target 2>&1 | Out-String
        Write-Host $out.Trim()
        Set-Content -Path $TargetFile -Value $target -Encoding ascii
        Start-Sleep -Milliseconds 800
        $state = (& $Adb -s $target get-state 2>&1 | Out-String).Trim()
        if ($state -eq 'device') { Write-Host "Connected to $target." -ForegroundColor Green }
        else {
            Write-Host "Not connected yet ($state)." -ForegroundColor Yellow
            Write-Host 'Look at the TV: if it asks "Allow debugging?", choose Always allow, then run connect again.'
            Write-Host 'If the TV uses Wireless debugging: pair once with .\tools\tv.ps1 pair <address>:<pairing port> <code>,'
            Write-Host 'then connect to the address and port shown on the Wireless debugging screen.'
        }
    }

    'pair' {
        if (-not $Address -or -not $Code) { throw 'Usage: .\tools\tv.ps1 pair <address>:<pairing port> <6 digit code>' }
        Write-Host ((& $Adb pair $Address $Code 2>&1 | Out-String).Trim())
    }

    'snapshot' {
        $state = Get-TvState
        $file = Join-Path $BackupDir ("snapshot-{0}.json" -f (Get-Date -Format 'yyyyMMdd-HHmmss'))
        $state | ConvertTo-Json -Depth 4 | Set-Content -Path $file -Encoding utf8
        # Raw extras, for a person to read if something goes wrong.
        Invoke-Shell 'pm list packages -3 --show-versioncode' | Set-Content -Path ($file -replace '\.json$', '-apps.txt') -Encoding utf8
        Show-State $state 'Saved snapshot'
        Write-Host "  File: $file"
    }

    'install' {
        $snap = Get-LatestSnapshot
        if (-not $snap) { throw 'No snapshot yet. Run .\tools\tv.ps1 snapshot first, so restore has something to go back to.' }
        if (-not (Test-Path $Apk)) { throw "No APK at $Apk. Build it first: .\gradlew assembleDebug" }
        Write-Host "Installing $Apk ..."
        Write-Host (Invoke-Adb @('install', '-r', $Apk))
    }

    'open' {
        Write-Host (Invoke-Shell "am start -n $Pkg/.HomeActivity")
    }

    'status' {
        Show-State (Get-TvState) 'TV now'
        $snap = Get-LatestSnapshot
        if ($snap) { Show-State $snap.State "Latest snapshot ($($snap.State.taken))" } else { Write-Host "`nNo snapshot yet." -ForegroundColor Yellow }
    }

    'restore' {
        $snap = Get-LatestSnapshot
        if (-not $snap) { throw 'No snapshot to restore from.' }
        $want = $snap.State
        $now = Get-TvState
        $plan = New-Object System.Collections.Generic.List[string]
        $actions = New-Object System.Collections.Generic.List[scriptblock]

        if ($now.ridgeInstalled -and -not $want.ridgeInstalled -and -not $KeepApp) {
            $plan.Add("Uninstall Ridge ($Pkg)")
            $actions.Add({ Invoke-Adb @('uninstall', $Pkg) | Out-Null })
        }
        foreach ($p in @($now.disabledPackages | Where-Object { @($want.disabledPackages) -notcontains $_ })) {
            $plan.Add("Switch back on: $p"); $actions.Add([scriptblock]::Create("Invoke-Shell 'pm enable $p' | Out-Null"))
        }
        foreach ($p in @($want.disabledPackages | Where-Object { @($now.disabledPackages) -notcontains $_ })) {
            $plan.Add("Switch back off: $p"); $actions.Add([scriptblock]::Create("Invoke-Shell 'pm disable-user --user 0 $p' -AllowFail | Out-Null"))
        }
        foreach ($k in @(
                @{ Key = 'enabled_accessibility_services'; Prop = 'accessibilityServices' },
                @{ Key = 'accessibility_enabled'; Prop = 'accessibilityEnabled' },
                @{ Key = 'enabled_notification_listeners'; Prop = 'notificationListeners' })) {
            $w = [string]$want.($k.Prop); $n = [string]$now.($k.Prop)
            if ($w -ne $n) {
                $plan.Add("Set $($k.Key) back to: $w")
                $actions.Add([scriptblock]::Create("Set-SecureSetting '$($k.Key)' '$w'"))
            }
        }
        $wantOverlay = if ($want.launcherxOverlay) { [string]$want.launcherxOverlay } else { 'default' }   # older snapshots: as Google ships it
        if ($now.launcherxOverlay -and $now.launcherxOverlay -ne $wantOverlay) {
            $plan.Add("Set Google TV home's background screens (overlay) back to: $wantOverlay")
            $actions.Add([scriptblock]::Create("Invoke-Shell 'appops set com.google.android.apps.tv.launcherx SYSTEM_ALERT_WINDOW $wantOverlay' -AllowFail | Out-Null"))
        }
        $wantHome = @($want.homeRoleHolders) | Select-Object -First 1
        if ($wantHome -and (@($now.homeRoleHolders) -join ',') -ne (@($want.homeRoleHolders) -join ',')) {
            $plan.Add("Give the Home role back to: $wantHome")
            $actions.Add([scriptblock]::Create("Invoke-Shell 'cmd role add-role-holder android.app.role.HOME $wantHome' -AllowFail | Out-Null"))
        }

        Show-State $want "Restoring to snapshot from $($want.taken)"
        if ($plan.Count -eq 0) { Write-Host "`nThe TV already matches the snapshot. Nothing to change." -ForegroundColor Green; break }
        Write-Host "`nPlan:" -ForegroundColor Cyan
        $plan | ForEach-Object { Write-Host "  - $_" }
        if (-not $Yes) {
            $answer = Read-Host "`nGo ahead? (y/N)"
            if ($answer -notmatch '^(y|yes)$') { Write-Host 'Nothing changed.'; break }
        }
        foreach ($a in $actions) { & $a }
        Invoke-Shell 'input keyevent KEYCODE_HOME' -AllowFail | Out-Null
        Show-State (Get-TvState) 'TV after restore'
    }
}
