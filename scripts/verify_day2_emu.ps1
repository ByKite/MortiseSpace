param(
    [string]$Device = "emulator-5554",
    [string]$OutDir = "D:\myStudy\AndroidProjects\pico-space-2026\verify-shots\mortisespace-day2"
)

$ErrorActionPreference = "Stop"
$adb = "D:\myAPP\AndroidStudio\Sdk\platform-tools\adb.exe"
$pico = "D:\myOther\nodejs\pico-cli.cmd"
$pkg = "com.bykite.mortisespace"
$apk = "D:\myStudy\AndroidProjects\pico-space-2026\MortiseSpace\app\build\outputs\apk\debug\app-debug.apk"

New-Item -ItemType Directory -Force -Path $OutDir | Out-Null

function Send-DebugCmd([string[]]$ExtraArgs) {
    $argsList = @("-s", $Device, "shell", "am", "broadcast", "-a", "$pkg.DEBUG_CMD", "-p", $pkg) + $ExtraArgs
    & $adb @argsList | Out-Null
}

function Capture-Shot([string]$Name) {
    $outFile = Join-Path $OutDir $Name
    & $pico capture screenshot -d $Device --spatial --size 1920x1080 --replace --out $outFile
    if (!(Test-Path $outFile)) {
        & $pico capture screenshot -d $Device --replace --out $outFile
    }
    Write-Host "[SHOT] $outFile ($(if (Test-Path $outFile) { (Get-Item $outFile).Length } else { 0 }) bytes)"
}

Write-Host "[1/8] Checking emulator device $Device..."
$devices = & $adb devices
if ($devices -notmatch "$Device\s+device") {
    & $pico emulator start
}

Write-Host "[2/8] Clearing lingering spatial tasks, clearing logcat, installing APK..."
& $adb -s $Device shell am force-stop $pkg | Out-Null
& $adb -s $Device shell am force-stop com.bykite.shadowsculpt | Out-Null
& $adb -s $Device shell am force-stop com.bykite.islecraft | Out-Null
& $adb -s $Device shell am force-stop com.bykite.fieldlens | Out-Null
& $adb -s $Device logcat -c
& $adb -s $Device install -r $apk

Write-Host "[3/8] Launching MortiseSpace (Day 2 Full 7-Joint & Guide Arrow Verification)..."
& $adb -s $Device shell am start -n "$pkg/.LaunchActivity"
Start-Sleep -Seconds 6

$pid1 = (& $adb -s $Device shell pidof $pkg).Trim()
Write-Host "Process PID=$pid1"
if (-not $pid1) { throw "MortiseSpace failed to launch!" }

Write-Host "[4/8] Shot 1: Half-Blind Dovetail + Live Extreme Params (46mm / 22deg / 0.40mm tol)..."
Send-DebugCmd @("--es", "cmd", "joint", "--es", "id", "dovetail")
Send-DebugCmd @("--es", "cmd", "params", "--ef", "beamWidthMm", "46.0", "--ef", "tenonLengthRatio", "0.95", "--ef", "dovetailAngleDeg", "22.0", "--ef", "toleranceMm", "0.40")
Send-DebugCmd @("--es", "cmd", "explode", "--ef", "value", "0.72")
Send-DebugCmd @("--es", "cmd", "angle", "--ef", "yaw", "38.0", "--ef", "pitch", "24.0")
Start-Sleep -Seconds 2
Capture-Shot "01_dovetail_exploded_params.png"

Write-Host "[5/8] Shot 2 & 3: Wedged Scarf Challenge + 3D Jade Hint Arrow + Full Unlock..."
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
Start-Sleep -Seconds 2
Capture-Shot "03_wedged_scarf_solved.png"

Write-Host "[6/8] Shot 4 & 5: Cross Half-Lap Exploded + Straight Tenon X-Ray (0.50mm Teaching Preset)..."
Send-DebugCmd @("--es", "cmd", "joint", "--es", "id", "cross_half_lap")
Send-DebugCmd @("--es", "cmd", "tab", "--es", "tab", "CATALOG")
Send-DebugCmd @("--es", "cmd", "explode", "--ef", "value", "0.70")
Send-DebugCmd @("--es", "cmd", "angle", "--ef", "yaw", "35.0", "--ef", "pitch", "25.0")
Start-Sleep -Seconds 2
Capture-Shot "04_cross_half_lap_exploded.png"

Send-DebugCmd @("--es", "cmd", "joint", "--es", "id", "straight_tenon")
Send-DebugCmd @("--es", "cmd", "params", "--ef", "beamWidthMm", "40.0", "--ef", "tenonLengthRatio", "1.05", "--ef", "dovetailAngleDeg", "14.0", "--ef", "toleranceMm", "0.50")
Send-DebugCmd @("--es", "cmd", "explode", "--ef", "value", "0.22")
Send-DebugCmd @("--es", "cmd", "xray", "--ez", "enabled", "true")
Start-Sleep -Seconds 2
Capture-Shot "05_straight_tenon_xray.png"

Write-Host "[7/8] Shot 6: Luban 6-Piece 2-Col Challenge Grid + Blocked Interference Flash..."
Send-DebugCmd @("--es", "cmd", "xray", "--ez", "enabled", "false")
Send-DebugCmd @("--es", "cmd", "params", "--ef", "beamWidthMm", "36.0", "--ef", "tenonLengthRatio", "0.85", "--ef", "dovetailAngleDeg", "14.0", "--ef", "toleranceMm", "0.20")
Send-DebugCmd @("--es", "cmd", "joint", "--es", "id", "luban_lock_6")
Send-DebugCmd @("--es", "cmd", "angle", "--ef", "yaw", "36.0", "--ef", "pitch", "24.0")
Start-Sleep -Milliseconds 600
Send-DebugCmd @("--es", "cmd", "pull", "--es", "part", "pillar_x1", "--es", "axis", "+X")
Start-Sleep -Milliseconds 350
Capture-Shot "06_luban6_challenge_2col_blocked.png"

Write-Host "[8/8] Shot 7: Song Dynasty Dougong Exploded + Export Banner Unclipped..."
Send-DebugCmd @("--es", "cmd", "joint", "--es", "id", "song_dougong")
Send-DebugCmd @("--es", "cmd", "tab", "--es", "tab", "CATALOG")
Send-DebugCmd @("--es", "cmd", "explode", "--ef", "value", "0.62")
Send-DebugCmd @("--es", "cmd", "angle", "--ef", "yaw", "30.0", "--ef", "pitch", "18.0")
Send-DebugCmd @("--es", "cmd", "export_stl")
Send-DebugCmd @("--es", "cmd", "export_json")
Start-Sleep -Seconds 2
Capture-Shot "07_song_dougong_export_unclipped.png"

$pid2 = (& $adb -s $Device shell pidof $pkg).Trim()
Write-Host "PID check: start=$pid1 end=$pid2"

$logPath = Join-Path $OutDir "day2_logcat.txt"
& $adb -s $Device logcat -d -s MortiseSpace:E AndroidRuntime:E | Out-File -Encoding utf8 $logPath
Write-Host "--- KEY LOGS ---"
Get-Content $logPath | Select-Object -Last 35

Write-Host "--- DEVICE EXPORTED DOUGONG FILES ---"
& $adb -s $Device shell "ls -la /sdcard/Android/data/$pkg/files/exports/song_dougong/"
