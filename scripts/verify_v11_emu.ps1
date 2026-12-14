param(
    [string]$Device = "emulator-5554",
    [string]$OutDir = "D:\myStudy\AndroidProjects\pico-space-2026\verify-shots\mortisespace-v11",
    [string]$VibeLabDir = "D:\myStudy\AndroidProjects\pico-space-2026\MortiseSpace-VibeLab-1.1.0"
)

$ErrorActionPreference = "Stop"
[Console]::OutputEncoding = [System.Text.Encoding]::UTF8
$adb = "D:\myAPP\AndroidStudio\Sdk\platform-tools\adb.exe"
$pico = "D:\myOther\nodejs\pico-cli.cmd"
$lockScript = "D:\myStudy\AndroidProjects\pico-space-2026\emu-lock.ps1"
$pkg = "com.bykite.mortisespace"
$apk = "D:\myStudy\AndroidProjects\pico-space-2026\MortiseSpace\app\build\outputs\apk\debug\app-debug.apk"

$lockStatus = (& $lockScript status | Out-String)
if ($lockStatus -notmatch "owner=mortisespace") {
    throw "Refusing to touch $Device without holding emu-lock.ps1 as owner=mortisespace! Current status: $lockStatus"
}

if (!(Test-Path $apk)) { throw "Debug APK not found: $apk" }
New-Item -ItemType Directory -Force -Path $OutDir | Out-Null
New-Item -ItemType Directory -Force -Path $VibeLabDir | Out-Null

function Send-DebugCmd([string[]]$ExtraArgs) {
    $argsList = @("-s", $Device, "shell", "am", "broadcast", "-a", "$pkg.DEBUG_CMD", "-p", $pkg) + $ExtraArgs
    $out = (& $adb @argsList 2>&1 | Out-String)
    if ($LASTEXITCODE -ne 0) { throw "ADB broadcast failed: $out" }
}

function Capture-2K([string]$FilePath) {
    if (Test-Path $FilePath) { Remove-Item -Force $FilePath }
    & $pico capture screenshot -d $Device --spatial --size 2560x1440 --replace --out $FilePath | Out-Null
    if (!(Test-Path $FilePath) -or (Get-Item $FilePath).Length -lt 100000) {
        throw "2K Screenshot capture failed or too small: $FilePath"
    }
    Write-Host "[2K SHOT] $FilePath ($((Get-Item $FilePath).Length) bytes)"
}

Write-Host "[1/10] Checking emulator device $Device..."
$devices = (& $adb devices | Out-String)
if ($devices -notmatch "$Device\s+device") {
    & $pico emulator start
}

$startStamp = (& $adb -s $Device shell "date '+%m-%d %H:%M:%S.000'").Trim()

Write-Host "[2/10] Clearing stray idle windows (under mortisespace lock) and installing v1.1.0 Debug APK..."
foreach ($idlePkg in @($pkg, "com.bykite.islecraft", "com.bykite.shadowsculpt", "com.bykite.fieldlens")) {
    & $adb -s $Device shell am force-stop $idlePkg | Out-Null
}
Start-Sleep -Seconds 1
& $adb -s $Device install -r $apk | Out-Null
if ($LASTEXITCODE -ne 0) { throw "APK install failed!" }

Write-Host "[3/10] Launching MortiseSpace v1.1.0..."
& $adb -s $Device shell am start -n "$pkg/.LaunchActivity" | Out-Null
Start-Sleep -Seconds 7

$pid1 = (& $adb -s $Device shell pidof $pkg).Trim()
if (-not $pid1) { throw "MortiseSpace failed to launch!" }
Write-Host "Process PID=$pid1"

# Shot 1 (VibeLab #1): Zongjiao 3-window exploded + 3D mm ruler + high-legibility typography
Write-Host "[4/10] VibeLab Shot 1: Zongjiao Exploded + 3D Millimeter Caliper Ruler..."
Send-DebugCmd @("--es", "cmd", "joint", "--es", "id", "zongjiao_corner")
Send-DebugCmd @("--es", "cmd", "tab", "--es", "tab", "CATALOG")
Send-DebugCmd @("--es", "cmd", "mode", "--es", "mode", "ORBIT")
Send-DebugCmd @("--es", "cmd", "ruler", "--ez", "enabled", "true")
Send-DebugCmd @("--es", "cmd", "xray", "--ez", "enabled", "false")
Send-DebugCmd @("--es", "cmd", "select_part", "--es", "part", "rail_z")
Send-DebugCmd @("--es", "cmd", "explode", "--ef", "value", "0.56")
Send-DebugCmd @("--es", "cmd", "angle", "--ef", "yaw", "36.0", "--ef", "pitch", "24.0")
Start-Sleep -Seconds 2
Capture-2K (Join-Path $VibeLabDir "screenshot-01-zongjiao-exploded.png")

# Shot 2 (VibeLab #2): Direct Spatial Pull Mode + Exact 3D Cinnabar Contact Ring (Zongjiao via drag_pull)
Write-Host "[5/10] VibeLab Shot 2: Direct Pull Mode + Exact 3D Cinnabar Contact Ring..."
Send-DebugCmd @("--es", "cmd", "explode", "--ef", "value", "0.0")
Send-DebugCmd @("--es", "cmd", "mode", "--es", "mode", "DIRECT_PULL")
Send-DebugCmd @("--es", "cmd", "angle", "--ef", "yaw", "36.0", "--ef", "pitch", "24.0")
Send-DebugCmd @("--es", "cmd", "select_part", "--es", "part", "rail_x")
Start-Sleep -Milliseconds 400
# Real view-space drag projected onto locked +X axis -> triggers SAT recoil + 3D contact ring!
Send-DebugCmd @("--es", "cmd", "drag_pull", "--ef", "dx", "0.08", "--ef", "dy", "0.02", "--ef", "dz", "0.0")
Start-Sleep -Milliseconds 450
Capture-2K (Join-Path $VibeLabDir "screenshot-02-direct-pull-contact-ring.png")

# Extra Shot A: Half-Blind Dovetail sloped cheek contact ring + clamped angle display
Write-Host "[6/10] Extra Check A: Half-Blind Dovetail Sloped Contact Ring & Clamped Angle..."
Send-DebugCmd @("--es", "cmd", "joint", "--es", "id", "dovetail")
Send-DebugCmd @("--es", "cmd", "params", "--ef", "beamWidthMm", "36.0", "--ef", "tenonLengthRatio", "1.15", "--ef", "dovetailAngleDeg", "24.0", "--ef", "toleranceMm", "0.20")
Send-DebugCmd @("--es", "cmd", "mode", "--es", "mode", "DIRECT_PULL")
Send-DebugCmd @("--es", "cmd", "angle", "--ef", "yaw", "34.0", "--ef", "pitch", "26.0")
Send-DebugCmd @("--es", "cmd", "pull", "--es", "part", "tail_board", "--es", "axis", "-X")
Start-Sleep -Milliseconds 450
Capture-2K (Join-Path $OutDir "check_dovetail_sloped_ring.png")

# Shot 3 (VibeLab #3): 15-Second Tour Highlight (Step 4) - Luban 6 Exploded + Color-Coded X-Ray + 3D Ruler
Write-Host "[7/10] VibeLab Shot 3: 15s Tour Highlight - Luban 6 Color X-Ray + 3D Ruler..."
Send-DebugCmd @("--es", "cmd", "params", "--ef", "beamWidthMm", "36.0", "--ef", "tenonLengthRatio", "0.85", "--ef", "dovetailAngleDeg", "14.0", "--ef", "toleranceMm", "0.20")
Send-DebugCmd @("--es", "cmd", "tour", "--es", "action", "step", "--ei", "step", "5")
Start-Sleep -Milliseconds 1400
Capture-2K (Join-Path $VibeLabDir "screenshot-03-luban6-tour-xray.png")
Send-DebugCmd @("--es", "cmd", "tour", "--es", "action", "stop")

# Shot 4 (VibeLab #4): Wedged Scarf 3-Star Disassembly -> Reverse Reassembly + 3D Jade Inward Arrow
Write-Host "[8/10] VibeLab Shot 4: Wedged Scarf 3-Star Disassembly & Reverse Reassembly..."
Send-DebugCmd @("--es", "cmd", "xray", "--ez", "enabled", "false")
Send-DebugCmd @("--es", "cmd", "joint", "--es", "id", "wedged_scarf")
Send-DebugCmd @("--es", "cmd", "tab", "--es", "tab", "CHALLENGE")
Send-DebugCmd @("--es", "cmd", "angle", "--ef", "yaw", "32.0", "--ef", "pitch", "22.0")
Start-Sleep -Milliseconds 300
Send-DebugCmd @("--es", "cmd", "step_solve")
Start-Sleep -Milliseconds 700
Send-DebugCmd @("--es", "cmd", "step_solve")
Start-Sleep -Milliseconds 900
# Capture 3-Star Disassembly Victory Card (with one-tap Reverse Reassembly button)
Capture-2K (Join-Path $OutDir "check_wedged_3star_victory.png")
# Start Reverse Reassembly + show 3D Jade Inward Guide Arrow + finish Master 3-Star
Send-DebugCmd @("--es", "cmd", "start_reassembly")
Start-Sleep -Milliseconds 500
Send-DebugCmd @("--es", "cmd", "hint")
Start-Sleep -Milliseconds 800
Capture-2K (Join-Path $VibeLabDir "screenshot-04-reassembly-guide.png")
Send-DebugCmd @("--es", "cmd", "step_solve")
Start-Sleep -Milliseconds 700
Send-DebugCmd @("--es", "cmd", "step_solve")
Start-Sleep -Milliseconds 700
Capture-2K (Join-Path $OutDir "check_wedged_master_complete.png")

# Shot 5 (VibeLab #5): Song Dynasty Dougong via Blueprint Preset Import + Atomic ZIP Export
Write-Host "[9/10] VibeLab Shot 5: Song Dougong Blueprint Import + Atomic ZIP Export..."
Send-DebugCmd @("--es", "cmd", "import_preset", "--es", "id", "song_dougong")
Start-Sleep -Milliseconds 500
Send-DebugCmd @("--es", "cmd", "params", "--ef", "beamWidthMm", "36.0", "--ef", "tenonLengthRatio", "0.88", "--ef", "dovetailAngleDeg", "14.0", "--ef", "toleranceMm", "0.20")
Send-DebugCmd @("--es", "cmd", "tab", "--es", "tab", "CATALOG")
Send-DebugCmd @("--es", "cmd", "explode", "--ef", "value", "0.58")
Send-DebugCmd @("--es", "cmd", "ruler", "--ez", "enabled", "true")
Send-DebugCmd @("--es", "cmd", "angle", "--ef", "yaw", "30.0", "--ef", "pitch", "20.0")
Send-DebugCmd @("--es", "cmd", "export_zip")
Start-Sleep -Seconds 2
Capture-2K (Join-Path $VibeLabDir "screenshot-05-song-dougong-zip.png")

# Extra Checks for remaining 2 joints (Cross Half-Lap + Straight Tenon) so all 7 are visually verified
Write-Host "[10/10] Extra Checks B & C: Cross Half-Lap & Straight Tenon + Malformed JSON Rejection..."
Send-DebugCmd @("--es", "cmd", "import_json", "--es", "json", "{bad_json")
Start-Sleep -Milliseconds 300
Send-DebugCmd @("--es", "cmd", "joint", "--es", "id", "cross_half_lap")
Send-DebugCmd @("--es", "cmd", "explode", "--ef", "value", "0.62")
Start-Sleep -Milliseconds 1200
Capture-2K (Join-Path $OutDir "check_cross_half_lap.png")

Send-DebugCmd @("--es", "cmd", "joint", "--es", "id", "straight_tenon")
Send-DebugCmd @("--es", "cmd", "explode", "--ef", "value", "0.62")
Start-Sleep -Milliseconds 1200
Capture-2K (Join-Path $OutDir "check_straight_tenon.png")

$pid2 = (& $adb -s $Device shell pidof $pkg).Trim()
if ($pid1 -ne $pid2 -or -not $pid2) {
    throw "PID changed or died during v1.1 verification! start=$pid1 end=$pid2"
}

$logPath = Join-Path $OutDir "v11_verify_logcat.txt"
& $adb -s $Device logcat -T "$startStamp" -d -s MortiseSpace:E AndroidRuntime:E | Out-File -Encoding utf8 $logPath
$logText = Get-Content -Raw $logPath

if ($logText -match "FATAL EXCEPTION|AndroidRuntime") {
    throw "AndroidRuntime crash detected in $logPath!"
}

foreach ($needle in @(
    "SpatialView v1.1 initialized",
    "DIRECT_DRAG part=rail_x axis=+X",
    "blocked=tail_board",
    "tour_step(5)",
    "phase=DISASSEMBLY_COMPLETE",
    "phase=REASSEMBLY",
    "phase=MASTER_COMPLETE",
    "IMPORT_BLUEPRINT ok=true",
    "joint=song_dougong",
    "IMPORT_BLUEPRINT ok=false",
    "code=INVALID_JSON",
    "EXPORT_ZIP",
    "public=Downloads/MortiseSpace/",
    "joint=cross_half_lap",
    "joint=straight_tenon"
)) {
    if ($logText -notmatch [regex]::Escape($needle)) {
        throw "Missing required v1.1 state marker in logcat: $needle"
    }
}

Write-Host "[PASS] All v1.1 emulator assertions & 5x2K VibeLab shots + 7-joint visual checks PASSED (PID=$pid1)!"
