param(
    [string]$Device = "emulator-5554",
    [string]$OutDir = "D:\myStudy\AndroidProjects\pico-space-2026\verify-shots\mortisespace-day1"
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

Write-Host "[1/7] Checking emulator device $Device..."
$devices = & $adb devices
if ($devices -notmatch "$Device\s+device") {
    Write-Host "Emulator not yet running, starting via pico-cli emulator start..."
    & $pico emulator start
}

Write-Host "[2/7] Clearing lingering spatial tasks, clearing logcat, installing APK..."
& $adb -s $Device shell am force-stop $pkg | Out-Null
& $adb -s $Device shell am force-stop com.bykite.shadowsculpt | Out-Null
& $adb -s $Device shell am force-stop com.bykite.islecraft | Out-Null
& $adb -s $Device shell am force-stop com.bykite.fieldlens | Out-Null
& $adb -s $Device logcat -c
& $adb -s $Device install -r $apk

Write-Host "[3/7] Launching MortiseSpace (3-Window Shared Space)..."
& $adb -s $Device shell am start -n "$pkg/.LaunchActivity"
Start-Sleep -Seconds 6

$pid1 = (& $adb -s $Device shell pidof $pkg).Trim()
Write-Host "Process PID=$pid1"
if (-not $pid1) { throw "MortiseSpace failed to launch!" }

Write-Host "[4/7] Shot 1: Assembled 3-window Zongjiao Corner (黑胡桃/花梨木/黄铜)..."
Send-DebugCmd @("--es", "cmd", "status")
Start-Sleep -Seconds 1
Capture-Shot "01_zongjiao_assembled_3win.png"

Write-Host "[5/7] Shot 2: Exploded View (爆炸视图 78%)..."
Send-DebugCmd @("--es", "cmd", "explode", "--ef", "value", "0.78")
Send-DebugCmd @("--es", "cmd", "angle", "--ef", "yaw", "42.0", "--ef", "pitch", "26.0")
Start-Sleep -Seconds 2
Capture-Shot "02_zongjiao_exploded.png"

Write-Host "[6/7] Shot 3: X-Ray Cutaway Mode (X光剖切 + 金线暗槽)..."
Send-DebugCmd @("--es", "cmd", "explode", "--ef", "value", "0.18")
Send-DebugCmd @("--es", "cmd", "xray", "--ez", "enabled", "true")
Start-Sleep -Seconds 2
Capture-Shot "03_zongjiao_xray.png"

Write-Host "[7/7] Shot 4: Luban 6-Piece Lock Exploded + Blocked Pull + STL/JSON Export..."
Send-DebugCmd @("--es", "cmd", "xray", "--ez", "enabled", "false")
Send-DebugCmd @("--es", "cmd", "joint", "--es", "id", "luban_lock_6")
Send-DebugCmd @("--es", "cmd", "explode", "--ef", "value", "0.68")
Start-Sleep -Seconds 2
Capture-Shot "04_luban6_exploded.png"

# Verify blocked pull red highlight + real STL/JSON export on device
Send-DebugCmd @("--es", "cmd", "explode", "--ef", "value", "0.0")
Start-Sleep -Milliseconds 700
Send-DebugCmd @("--es", "cmd", "pull", "--es", "part", "pillar_x1", "--es", "axis", "+X")
Start-Sleep -Milliseconds 350
Capture-Shot "05_luban6_blocked_interference.png"

Send-DebugCmd @("--es", "cmd", "export_stl")
Send-DebugCmd @("--es", "cmd", "export_json")
Start-Sleep -Seconds 1

# Extra shot: Song Dynasty miniature Dougong exploded
Send-DebugCmd @("--es", "cmd", "joint", "--es", "id", "song_dougong")
Send-DebugCmd @("--es", "cmd", "explode", "--ef", "value", "0.62")
Send-DebugCmd @("--es", "cmd", "angle", "--ef", "yaw", "32.0", "--ef", "pitch", "20.0")
Start-Sleep -Seconds 2
Capture-Shot "06_song_dougong_exploded.png"

$pid2 = (& $adb -s $Device shell pidof $pkg).Trim()
Write-Host "PID check: start=$pid1 end=$pid2"

$logPath = Join-Path $OutDir "day1_logcat.txt"
& $adb -s $Device logcat -d -s MortiseSpace:E AndroidRuntime:E | Out-File -Encoding utf8 $logPath
Write-Host "--- KEY LOGS ---"
Get-Content $logPath | Select-Object -Last 30

Write-Host "--- DEVICE EXPORTED FILES ---"
& $adb -s $Device shell "ls -la /sdcard/Android/data/$pkg/files/exports/luban_lock_6/"
