param(
    [string]$Device = "emulator-5554",
    [string]$OutDir = "D:\myStudy\AndroidProjects\pico-space-2026\verify-shots\mortisespace-day2"
)

$ErrorActionPreference = "Stop"
$adb = "D:\myAPP\AndroidStudio\Sdk\platform-tools\adb.exe"
$pico = "D:\myOther\nodejs\pico-cli.cmd"
$lockScript = "D:\myStudy\AndroidProjects\pico-space-2026\emu-lock.ps1"
$pkg = "com.bykite.mortisespace"
$apk = "D:\myStudy\AndroidProjects\pico-space-2026\MortiseSpace\app\build\outputs\apk\debug\app-debug.apk"

# P1-6: Enforce emulator lock ownership before touching emulator-5554
$lockStatus = (& $lockScript status | Out-String)
if ($lockStatus -notmatch "owner=mortisespace") {
    throw "Refusing to touch $Device without holding emu-lock.ps1 as owner=mortisespace! Current status: $lockStatus"
}

New-Item -ItemType Directory -Force -Path $OutDir | Out-Null

function Send-DebugCmd([string[]]$ExtraArgs) {
    $argsList = @("-s", $Device, "shell", "am", "broadcast", "-a", "$pkg.DEBUG_CMD", "-p", $pkg) + $ExtraArgs
    $out = & $adb @argsList 2>&1
    if ($LASTEXITCODE -ne 0) { throw "ADB broadcast failed: $out" }
}

function Capture-Shot([string]$Name) {
    $outFile = Join-Path $OutDir $Name
    if (Test-Path $outFile) { Remove-Item -Force $outFile }
    & $pico capture screenshot -d $Device --spatial --size 1920x1080 --replace --out $outFile
    if (!(Test-Path $outFile) -or (Get-Item $outFile).Length -lt 50000) {
        throw "Screenshot capture failed or file too small: $outFile"
    }
    Write-Host "[SHOT] $outFile ($((Get-Item $outFile).Length) bytes)"
}

Write-Host "[1/8] Checking emulator device $Device..."
$devices = & $adb devices
if ($devices -notmatch "$Device\s+device") {
    & $pico emulator start
}

# Non-destructive logcat anchor timestamp (never clears shared emulator logcat)
$startStamp = (& $adb -s $Device shell "date '+%m-%d %H:%M:%S.000'").Trim()

Write-Host "[2/8] Stopping previous $pkg instance and installing APK (never touching sibling packages)..."
& $adb -s $Device shell am force-stop $pkg | Out-Null
& $adb -s $Device install -r $apk
if ($LASTEXITCODE -ne 0) { throw "APK install failed!" }

Write-Host "[3/8] Launching MortiseSpace (Day 2/3 Audit-Hardened Full 7-Joint Verification)..."
& $adb -s $Device shell am start -n "$pkg/.LaunchActivity"
Start-Sleep -Seconds 6

$pid1 = (& $adb -s $Device shell pidof $pkg).Trim()
Write-Host "Process PID=$pid1"
if (-not $pid1) { throw "MortiseSpace failed to launch!" }

Write-Host "[4/8] Shot 1: Half-Blind Dovetail + Clamped Angle Display (36mm / 1.15x / 24deg -> effective ~20.6deg)..."
Send-DebugCmd @("--es", "cmd", "joint", "--es", "id", "dovetail")
Send-DebugCmd @("--es", "cmd", "params", "--ef", "beamWidthMm", "36.0", "--ef", "tenonLengthRatio", "1.15", "--ef", "dovetailAngleDeg", "24.0", "--ef", "toleranceMm", "0.20")
Send-DebugCmd @("--es", "cmd", "explode", "--ef", "value", "0.72")
Send-DebugCmd @("--es", "cmd", "angle", "--ef", "yaw", "38.0", "--ef", "pitch", "24.0")
Start-Sleep -Seconds 2
Capture-Shot "01_dovetail_clamped_angle.png"

Write-Host "[5/8] Shot 2 & 3: Wedged Scarf Hint Arrow + Full Unlock + Post-Solve Guard..."
Send-DebugCmd @("--es", "cmd", "params", "--ef", "beamWidthMm", "36.0", "--ef", "tenonLengthRatio", "0.85", "--ef", "dovetailAngleDeg", "14.0", "--ef", "toleranceMm", "0.20")
Send-DebugCmd @("--es", "cmd", "joint", "--es", "id", "wedged_scarf")
Send-DebugCmd @("--es", "cmd", "angle", "--ef", "yaw", "32.0", "--ef", "pitch", "20.0")
Start-Sleep -Milliseconds 400
Send-DebugCmd @("--es", "cmd", "hint")
Start-Sleep -Milliseconds 900
Capture-Shot "02_wedged_scarf_hint_arrow.png"

Send-DebugCmd @("--es", "cmd", "step_solve")
Start-Sleep -Milliseconds 900
Send-DebugCmd @("--es", "cmd", "step_solve")
Start-Sleep -Milliseconds 700
# Verify post-solve extra pull is rejected (stays removed=2, never 3/2!)
Send-DebugCmd @("--es", "cmd", "pull", "--es", "part", "right_beam", "--es", "axis", "+X")
Start-Sleep -Seconds 1
Capture-Shot "03_wedged_scarf_solved_locked.png"

Write-Host "[6/8] Shot 4 & 5: Cross Half-Lap + Zongjiao Color-Coded X-Ray..."
Send-DebugCmd @("--es", "cmd", "joint", "--es", "id", "cross_half_lap")
Send-DebugCmd @("--es", "cmd", "tab", "--es", "tab", "CATALOG")
Send-DebugCmd @("--es", "cmd", "explode", "--ef", "value", "0.70")
Send-DebugCmd @("--es", "cmd", "angle", "--ef", "yaw", "35.0", "--ef", "pitch", "25.0")
Start-Sleep -Seconds 2
Capture-Shot "04_cross_half_lap_exploded.png"

Send-DebugCmd @("--es", "cmd", "joint", "--es", "id", "zongjiao_corner")
Send-DebugCmd @("--es", "cmd", "explode", "--ef", "value", "0.18")
Send-DebugCmd @("--es", "cmd", "xray", "--ez", "enabled", "true")
Start-Sleep -Seconds 2
Capture-Shot "05_zongjiao_color_xray.png"

Write-Host "[7/8] Shot 6: Luban 6-Piece 2-Col Challenge Grid + SAT-Bounded Blocked Recoil..."
Send-DebugCmd @("--es", "cmd", "xray", "--ez", "enabled", "false")
Send-DebugCmd @("--es", "cmd", "joint", "--es", "id", "luban_lock_6")
Send-DebugCmd @("--es", "cmd", "angle", "--ef", "yaw", "36.0", "--ef", "pitch", "24.0")
Start-Sleep -Milliseconds 600
Send-DebugCmd @("--es", "cmd", "pull", "--es", "part", "pillar_x1", "--es", "axis", "+X")
Start-Sleep -Milliseconds 350
Capture-Shot "06_luban6_challenge_2col_blocked.png"

Write-Host "[8/8] Shot 7: Song Dynasty Dougong Exploded + Atomic ZIP Export to Downloads..."
Send-DebugCmd @("--es", "cmd", "joint", "--es", "id", "song_dougong")
Send-DebugCmd @("--es", "cmd", "tab", "--es", "tab", "CATALOG")
Send-DebugCmd @("--es", "cmd", "explode", "--ef", "value", "0.62")
Send-DebugCmd @("--es", "cmd", "angle", "--ef", "yaw", "30.0", "--ef", "pitch", "18.0")
Send-DebugCmd @("--es", "cmd", "export_zip")
Start-Sleep -Seconds 2
Capture-Shot "07_song_dougong_zip_export.png"

$pid2 = (& $adb -s $Device shell pidof $pkg).Trim()
Write-Host "PID check: start=$pid1 end=$pid2"
if ($pid1 -ne $pid2 -or -not $pid2) {
    throw "PID changed or process died during verification! start=$pid1 end=$pid2"
}

$logPath = Join-Path $OutDir "day2_logcat.txt"
& $adb -s $Device logcat -T "$startStamp" -d -s MortiseSpace:E AndroidRuntime:E | Out-File -Encoding utf8 $logPath
$logText = Get-Content -Raw $logPath

if ($logText -match "FATAL EXCEPTION|AndroidRuntime") {
    throw "AndroidRuntime crash detected in $logPath!"
}
foreach ($needle in @(
    "joint=dovetail",
    "hint(brass_wedge,+Z)",
    "attemptPull(right_beam,+X) joint=wedged_scarf parts=3 tris=1232 explode=0.00 xray=false tab=CHALLENGE removed=2",
    "joint=zongjiao_corner",
    "xray=true",
    "blocked=pillar_x1",
    "EXPORT_ZIP",
    "public=Downloads/MortiseSpace/"
)) {
    if ($logText -notmatch [regex]::Escape($needle)) {
        throw "Expected state readback missing in logcat: $needle"
    }
}

Write-Host "--- PUBLIC DOWNLOADS ZIP CHECK ---"
$dlList = (& $adb -s $Device shell "ls -la /sdcard/Download/MortiseSpace/" | Out-String)
Write-Host $dlList
if ($dlList -notmatch "\.zip") {
    throw "No exported .zip found in /sdcard/Download/MortiseSpace/!"
}

Write-Host "[PASS] All Day 2/3 assertions passed cleanly (PID=$pid1, atomic ZIP verified in Downloads/MortiseSpace)."
