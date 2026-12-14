param(
    [string]$Device = "emulator-5554",
    [string]$OutDir = "D:\myStudy\AndroidProjects\pico-space-2026\verify-shots\mortisespace-day1"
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

Write-Host "[1/7] Checking emulator device $Device..."
$devices = & $adb devices
if ($devices -notmatch "$Device\s+device") {
    & $pico emulator start
}

# Capture non-destructive logcat anchor timestamp instead of clearing shared logcat
$startStamp = (& $adb -s $Device shell "date '+%m-%d %H:%M:%S.000'").Trim()

Write-Host "[2/7] Stopping previous $pkg instance and installing APK (never touching sibling packages)..."
& $adb -s $Device shell am force-stop $pkg | Out-Null
& $adb -s $Device install -r $apk
if ($LASTEXITCODE -ne 0) { throw "APK install failed!" }

Write-Host "[3/7] Launching MortiseSpace (3-Window Shared Space)..."
& $adb -s $Device shell am start -n "$pkg/.LaunchActivity"
Start-Sleep -Seconds 6

$pid1 = (& $adb -s $Device shell pidof $pkg).Trim()
Write-Host "Process PID=$pid1"
if (-not $pid1) { throw "MortiseSpace failed to launch!" }

Write-Host "[4/7] Shot 1: Assembled 3-window Zongjiao Corner..."
Send-DebugCmd @("--es", "cmd", "status")
Start-Sleep -Seconds 1
Capture-Shot "01_zongjiao_assembled_3win.png"

Write-Host "[5/7] Shot 2: Exploded View (78%)..."
Send-DebugCmd @("--es", "cmd", "explode", "--ef", "value", "0.78")
Send-DebugCmd @("--es", "cmd", "angle", "--ef", "yaw", "42.0", "--ef", "pitch", "26.0")
Start-Sleep -Seconds 2
Capture-Shot "02_zongjiao_exploded.png"

Write-Host "[6/7] Shot 3: X-Ray Cutaway Mode (Color-Coded Wireframe)..."
Send-DebugCmd @("--es", "cmd", "explode", "--ef", "value", "0.18")
Send-DebugCmd @("--es", "cmd", "xray", "--ez", "enabled", "true")
Start-Sleep -Seconds 2
Capture-Shot "03_zongjiao_xray.png"

Write-Host "[7/7] Shot 4-6: Luban 6 Exploded, Blocked SAT Pull, Atomic ZIP Export, Song Dougong..."
Send-DebugCmd @("--es", "cmd", "xray", "--ez", "enabled", "false")
Send-DebugCmd @("--es", "cmd", "joint", "--es", "id", "luban_lock_6")
Send-DebugCmd @("--es", "cmd", "explode", "--ef", "value", "0.68")
Start-Sleep -Seconds 2
Capture-Shot "04_luban6_exploded.png"

Send-DebugCmd @("--es", "cmd", "explode", "--ef", "value", "0.0")
Start-Sleep -Milliseconds 700
Send-DebugCmd @("--es", "cmd", "pull", "--es", "part", "pillar_x1", "--es", "axis", "+X")
Start-Sleep -Milliseconds 350
Capture-Shot "05_luban6_blocked_interference.png"

Send-DebugCmd @("--es", "cmd", "export_zip")
Start-Sleep -Seconds 1

Send-DebugCmd @("--es", "cmd", "joint", "--es", "id", "song_dougong")
Send-DebugCmd @("--es", "cmd", "explode", "--ef", "value", "0.62")
Send-DebugCmd @("--es", "cmd", "angle", "--ef", "yaw", "32.0", "--ef", "pitch", "20.0")
Start-Sleep -Seconds 2
Capture-Shot "06_song_dougong_exploded.png"

$pid2 = (& $adb -s $Device shell pidof $pkg).Trim()
Write-Host "PID check: start=$pid1 end=$pid2"
if ($pid1 -ne $pid2 -or -not $pid2) {
    throw "PID changed or process died during verification! start=$pid1 end=$pid2"
}

$logPath = Join-Path $OutDir "day1_logcat.txt"
& $adb -s $Device logcat -T "$startStamp" -d -s MortiseSpace:E AndroidRuntime:E | Out-File -Encoding utf8 $logPath
$logText = Get-Content -Raw $logPath

if ($logText -match "FATAL EXCEPTION|AndroidRuntime") {
    throw "AndroidRuntime crash detected in $logPath!"
}
foreach ($needle in @("joint=zongjiao_corner", "xray=true", "joint=luban_lock_6", "blocked=pillar_x1", "EXPORT_ZIP", "joint=song_dougong")) {
    if ($logText -notmatch [regex]::Escape($needle)) {
        throw "Expected state readback missing in logcat: $needle"
    }
}

Write-Host "[PASS] Day 1 emulator verification assertions all passed (PID=$pid1)."
