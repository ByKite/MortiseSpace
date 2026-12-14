param(
    [string]$Device = "emulator-5554",
    [int]$DurationSeconds = 1830,
    [string]$OutDir = "D:\myStudy\VibeCoding\Hackathon\entries\2026-12-pico-mortisespace\soak_evidence"
)

$ErrorActionPreference = "Stop"
$adb = "D:\myAPP\AndroidStudio\Sdk\platform-tools\adb.exe"
$aapt = "D:\myAPP\AndroidStudio\Sdk\build-tools\35.0.0\aapt.exe"
$pico = "D:\myOther\nodejs\pico-cli.cmd"
$lockScript = "D:\myStudy\AndroidProjects\pico-space-2026\emu-lock.ps1"
$repoDir = "D:\myStudy\AndroidProjects\pico-space-2026\MortiseSpace"
$pkg = "com.bykite.mortisespace"
$apk = Join-Path $repoDir "app\build\outputs\apk\debug\app-debug.apk"

# Mandatory lock ownership verification (never touch shared emulator without mortisespace lock)
$lockStatus = (& $lockScript status | Out-String)
if ($lockStatus -notmatch "owner=mortisespace") {
    throw "Refusing to run soak test on $Device without holding emu-lock.ps1 as owner=mortisespace! Current status: $lockStatus"
}

if (!(Test-Path $apk)) {
    throw "APK not found: $apk"
}

New-Item -ItemType Directory -Force -Path $OutDir | Out-Null

function Send-DebugCmd([string[]]$ExtraArgs) {
    $argsList = @("-s", $Device, "shell", "am", "broadcast", "-a", "$pkg.DEBUG_CMD", "-p", $pkg) + $ExtraArgs
    $prevPref = $ErrorActionPreference
    $ErrorActionPreference = "Continue"
    try {
        for ($attempt = 1; $attempt -le 2; $attempt++) {
            $out = (& $adb @argsList 2>&1 | Out-String)
            if ($LASTEXITCODE -eq 0) { return }
            if ($attempt -lt 2) {
                Start-Sleep -Seconds 2
            } else {
                throw "ADB broadcast failed (exit=$LASTEXITCODE): $out"
            }
        }
    } finally {
        $ErrorActionPreference = $prevPref
    }
}

function Capture-Shot([string]$Name) {
    $outFile = Join-Path $OutDir $Name
    if (Test-Path $outFile) { Remove-Item -Force $outFile }
    $prevPref = $ErrorActionPreference
    $ErrorActionPreference = "Continue"
    try {
        & $pico capture screenshot -d $Device --spatial --size 1920x1080 --replace --out $outFile 2>&1 | Out-Null
    } finally {
        $ErrorActionPreference = $prevPref
    }
    if (!(Test-Path $outFile) -or (Get-Item $outFile).Length -lt 50000) {
        throw "Screenshot capture failed or file too small: $outFile"
    }
    return (Get-Item $outFile).Length
}

function Get-AppPid() {
    $prevPref = $ErrorActionPreference
    $ErrorActionPreference = "Continue"
    try {
        return (& $adb -s $Device shell pidof $pkg 2>$null | Out-String).Trim()
    } finally {
        $ErrorActionPreference = $prevPref
    }
}

function Get-AppPssKb() {
    $prevPref = $ErrorActionPreference
    $ErrorActionPreference = "Continue"
    try {
        $memOut = (& $adb -s $Device shell dumpsys meminfo $pkg 2>$null | Out-String)
    } finally {
        $ErrorActionPreference = $prevPref
    }
    if ($memOut -match "TOTAL PSS:\s+(\d+)") {
        return [int]$Matches[1]
    }
    if ($memOut -match "TOTAL\s+(\d+)") {
        return [int]$Matches[1]
    }
    return -1
}

$commitId = (& git -C $repoDir rev-parse HEAD).Trim()
$commitShort = (& git -C $repoDir rev-parse --short HEAD).Trim()
$apkHash = (Get-FileHash -Algorithm SHA256 -LiteralPath $apk).Hash
$apkBytes = (Get-Item $apk).Length
$aaptSummary = (& $aapt dump badging $apk | Select-String -Pattern "^(package:|sdkVersion:|targetSdkVersion:|native-code:)" | Out-String).Trim()

Write-Host "=== MortiseSpace 30-Minute Soak & Cold-Launch Recovery ==="
Write-Host "Commit: $commitId | APK SHA-256: $apkHash ($apkBytes bytes)"
Write-Host "Target duration: ${DurationSeconds}s | Output: $OutDir"

$devices = (& $adb devices | Out-String)
if ($devices -notmatch "$Device\s+device") {
    & $pico emulator start
}

# Non-destructive logcat anchor timestamp (never clears shared emulator logcat)
$startStamp = (& $adb -s $Device shell "date '+%m-%d %H:%M:%S.000'").Trim()
$wallStartIso = (Get-Date).ToString("yyyy-MM-ddTHH:mm:ssK")
Write-Host "[ANCHOR] Device logcat timestamp: $startStamp | Wall start: $wallStartIso"

Write-Host "[PHASE 0] Cold-launch -> interact -> force-stop -> relaunch recovery check..."
& $adb -s $Device shell am force-stop $pkg | Out-Null
& $adb -s $Device install -r $apk | Out-Null
if ($LASTEXITCODE -ne 0) { throw "APK install failed!" }

& $adb -s $Device shell am start -n "$pkg/.LaunchActivity" | Out-Null
Start-Sleep -Seconds 6
$coldPid1 = Get-AppPid
if (-not $coldPid1) { throw "Cold-launch #1 failed: empty PID" }
Write-Host "[PHASE 0] Cold-launch #1 PID=$coldPid1"

# Interact in first process before force-stop
Send-DebugCmd @("--es", "cmd", "joint", "--es", "id", "luban_lock_6")
Start-Sleep -Milliseconds 500
Send-DebugCmd @("--es", "cmd", "pull", "--es", "part", "pillar_x1", "--es", "axis", "+X")
Start-Sleep -Milliseconds 500
Send-DebugCmd @("--es", "cmd", "hint")
Start-Sleep -Milliseconds 500
Send-DebugCmd @("--es", "cmd", "params", "--ef", "beamWidthMm", "38.0", "--ef", "tenonLengthRatio", "0.90", "--ef", "dovetailAngleDeg", "15.0", "--ef", "toleranceMm", "0.25")
Start-Sleep -Milliseconds 500
Send-DebugCmd @("--es", "cmd", "export_zip")
Start-Sleep -Seconds 2
$coldPid1Check = Get-AppPid
if ($coldPid1Check -ne $coldPid1) { throw "Cold-launch #1 PID changed before stop ($coldPid1 -> $coldPid1Check)" }

# Force-stop ONLY our package and verify clean termination
& $adb -s $Device shell am force-stop $pkg | Out-Null
Start-Sleep -Seconds 3
$afterStopPid = Get-AppPid
if ($afterStopPid) { throw "Process failed to stop cleanly after force-stop: PID=$afterStopPid" }

# Relaunch fresh process for the >=30 min continuous soak
& $adb -s $Device shell am start -n "$pkg/.LaunchActivity" | Out-Null
Start-Sleep -Seconds 6
$soakPidStart = Get-AppPid
if (-not $soakPidStart) { throw "Relaunch after force-stop failed: empty PID" }
if ($soakPidStart -eq $coldPid1) { throw "Relaunch PID unexpectedly matched old PID ($soakPidStart)" }
Send-DebugCmd @("--es", "cmd", "status")
Start-Sleep -Seconds 1
Write-Host "[PHASE 0 PASS] Cold-launch recovery verified: PID $coldPid1 -> stopped -> fresh PID $soakPidStart"

$shotStartBytes = Capture-Shot "01_soak_start.png"
Write-Host "[SHOT] 01_soak_start.png ($shotStartBytes bytes)"

# Prepare heartbeat CSV
$csvPath = Join-Path $OutDir "soak_heartbeat.csv"
"sample,elapsed_s,wall_time,pid,total_pss_kb,total_pss_mib,joint,cycle,exports_so_far" | Out-File -Encoding utf8 $csvPath

$joints = @(
    @{ id = "zongjiao_corner"; blockedPart = "rail_x"; blockedAxis = "+X"; solveSteps = 2; w = 36.0; r = 0.85; a = 14.0; t = 0.20 },
    @{ id = "dovetail";        blockedPart = "tail_board"; blockedAxis = "-X"; solveSteps = 1; w = 36.0; r = 1.15; a = 24.0; t = 0.20 },
    @{ id = "luban_lock_6";    blockedPart = "pillar_x1"; blockedAxis = "+X"; solveSteps = 2; w = 34.0; r = 0.85; a = 14.0; t = 0.15 },
    @{ id = "wedged_scarf";    blockedPart = "left_beam"; blockedAxis = "-X"; solveSteps = 2; w = 36.0; r = 0.85; a = 14.0; t = 0.20 },
    @{ id = "song_dougong";    blockedPart = "nidaogong"; blockedAxis = "+Y"; solveSteps = 2; w = 38.0; r = 0.90; a = 15.0; t = 0.20 },
    @{ id = "cross_half_lap";  blockedPart = "upper_beam"; blockedAxis = "+X"; solveSteps = 1; w = 40.0; r = 0.95; a = 14.0; t = 0.00 },
    @{ id = "straight_tenon";  blockedPart = "rail"; blockedAxis = "-X"; solveSteps = 1; w = 32.0; r = 1.00; a = 14.0; t = 0.50 }
)

$sw = [System.Diagnostics.Stopwatch]::StartNew()
$cycle = 0
$sampleIdx = 0
$exportsCount = 1 # 1 already done during Phase 0
$midShotCaptured = $false
$shotMidBytes = 0
$pssSamples = New-Object System.Collections.Generic.List[int]

function Record-Heartbeat([string]$JointId, [int]$CycleNum) {
    $script:sampleIdx++
    $el = [math]::Round($sw.Elapsed.TotalSeconds, 1)
    $curPid = Get-AppPid
    if ($curPid -ne $soakPidStart) {
        throw "SOAK ABORTED at ${el}s: PID changed or process died! expected=$soakPidStart actual='$curPid'"
    }
    $pssKb = Get-AppPssKb
    if ($pssKb -gt 0) { $pssSamples.Add($pssKb) }
    $pssMib = if ($pssKb -gt 0) { [math]::Round($pssKb / 1024.0, 2) } else { -1 }
    $wt = (Get-Date).ToString("HH:mm:ss")
    "$($script:sampleIdx),$el,$wt,$curPid,$pssKb,$pssMib,$JointId,$CycleNum,$($script:exportsCount)" | Out-File -Append -Encoding utf8 $csvPath
    Write-Host "[HB #$($script:sampleIdx)] t=${el}s | PID=$curPid | PSS=${pssMib} MiB | joint=$JointId | cycle=$CycleNum | zips=$($script:exportsCount)"
}

# Initial heartbeat at t~0s
Record-Heartbeat "zongjiao_corner" 0
$lastHbSec = 0.0

Write-Host "[PHASE 1] Starting continuous soak loop for ${DurationSeconds}s (~$([math]::Round($DurationSeconds/60.0,1)) min)..."
while ($sw.Elapsed.TotalSeconds -lt $DurationSeconds) {
    $spec = $joints[$cycle % $joints.Count]
    $jid = $spec.id

    # 1. Switch joint & mutate parameters
    Send-DebugCmd @("--es", "cmd", "joint", "--es", "id", $jid)
    Start-Sleep -Seconds 2
    $wShift = [math]::Round($spec.w + (($cycle % 3) - 1) * 2.0, 1)
    Send-DebugCmd @(
        "--es", "cmd", "params",
        "--ef", "beamWidthMm", "$wShift",
        "--ef", "tenonLengthRatio", "$($spec.r)",
        "--ef", "dovetailAngleDeg", "$($spec.a)",
        "--ef", "toleranceMm", "$($spec.t)"
    )
    Start-Sleep -Seconds 2

    # 2. Explode + orbit + color-coded X-ray cycle
    Send-DebugCmd @("--es", "cmd", "tab", "--es", "tab", "CATALOG")
    Send-DebugCmd @("--es", "cmd", "explode", "--ef", "value", "0.68")
    $yaw = (28 + ($cycle * 19) % 330) * 1.0
    Send-DebugCmd @("--es", "cmd", "angle", "--ef", "yaw", "$yaw", "--ef", "pitch", "22.0")
    Start-Sleep -Seconds 3

    Send-DebugCmd @("--es", "cmd", "xray", "--ez", "enabled", "true")
    Start-Sleep -Seconds 3
    Send-DebugCmd @("--es", "cmd", "xray", "--ez", "enabled", "false")
    Send-DebugCmd @("--es", "cmd", "explode", "--ef", "value", "0.0")
    Start-Sleep -Seconds 2

    # 3. Challenge mode: direct-pull blocked contact ring -> hint jade arrow -> step_solve -> reverse reassembly
    Send-DebugCmd @("--es", "cmd", "mode", "--es", "mode", "DIRECT_PULL")
    Send-DebugCmd @("--es", "cmd", "ruler", "--ez", "enabled", "$(if (($cycle % 2) -eq 0) { 'true' } else { 'false' })")
    Send-DebugCmd @("--es", "cmd", "pull", "--es", "part", $spec.blockedPart, "--es", "axis", $spec.blockedAxis)
    Start-Sleep -Seconds 2
    Send-DebugCmd @("--es", "cmd", "hint")
    Start-Sleep -Seconds 2
    for ($s = 0; $s -lt $spec.solveSteps; $s++) {
        Send-DebugCmd @("--es", "cmd", "step_solve")
        Start-Sleep -Seconds 2
    }
    # Verify reverse reassembly & master completion on fully solved joints
    if ($spec.id -in @("zongjiao_corner", "dovetail", "wedged_scarf", "cross_half_lap", "straight_tenon")) {
        Send-DebugCmd @("--es", "cmd", "start_reassembly")
        Start-Sleep -Milliseconds 500
        for ($s = 0; $s -lt $spec.solveSteps; $s++) {
            Send-DebugCmd @("--es", "cmd", "step_solve")
            Start-Sleep -Seconds 1
        }
    }
    # Periodically exercise strict blueprint preset import
    if (($cycle % 7) -eq 0) {
        Send-DebugCmd @("--es", "cmd", "import_preset", "--es", "id", "zongjiao_corner")
        Start-Sleep -Seconds 1
    }

    # 4. Periodic atomic manufacturing ZIP export (every 8 cycles -> ~7-8 zips across 30 min)
    if (($cycle % 8) -eq 0) {
        Send-DebugCmd @("--es", "cmd", "export_zip")
        $exportsCount++
        Start-Sleep -Seconds 2
    }

    # 5. Reset view cleanly
    Send-DebugCmd @("--es", "cmd", "reset")
    Start-Sleep -Seconds 3

    $cycle++

    # Midpoint screenshot at >= 900s (15 min)
    if (-not $midShotCaptured -and $sw.Elapsed.TotalSeconds -ge 900) {
        Send-DebugCmd @("--es", "cmd", "joint", "--es", "id", "song_dougong")
        Send-DebugCmd @("--es", "cmd", "explode", "--ef", "value", "0.60")
        Start-Sleep -Seconds 2
        $shotMidBytes = Capture-Shot "02_soak_mid_15m.png"
        Write-Host "[SHOT] 02_soak_mid_15m.png ($shotMidBytes bytes) at t=$([math]::Round($sw.Elapsed.TotalSeconds,1))s"
        $midShotCaptured = $true
    }

    # Heartbeat + PID + PSS sampling at least every 60s
    if (($sw.Elapsed.TotalSeconds - $lastHbSec) -ge 55.0) {
        Record-Heartbeat $jid $cycle
        $lastHbSec = $sw.Elapsed.TotalSeconds
    }
}

$sw.Stop()
$totalElapsed = [math]::Round($sw.Elapsed.TotalSeconds, 1)
$wallEndIso = (Get-Date).ToString("yyyy-MM-ddTHH:mm:ssK")

# Final view & end screenshot
Send-DebugCmd @("--es", "cmd", "joint", "--es", "id", "zongjiao_corner")
Send-DebugCmd @("--es", "cmd", "explode", "--ef", "value", "0.52")
Send-DebugCmd @("--es", "cmd", "angle", "--ef", "yaw", "36.0", "--ef", "pitch", "24.0")
Start-Sleep -Seconds 2
$shotEndBytes = Capture-Shot "03_soak_end_30m.png"
Write-Host "[SHOT] 03_soak_end_30m.png ($shotEndBytes bytes)"

Record-Heartbeat "zongjiao_corner" $cycle
$soakPidEnd = Get-AppPid
if ($soakPidEnd -ne $soakPidStart) {
    throw "Final PID mismatch: start=$soakPidStart end=$soakPidEnd"
}
if ($totalElapsed -lt 1800) {
    throw "Soak duration below 1800s gate: ${totalElapsed}s"
}

Write-Host "[PHASE 2] Dumping non-destructive logcat & verifying assertions..."
$logPath = Join-Path $OutDir "soak_logcat.txt"
& $adb -s $Device logcat -T "$startStamp" -d -s MortiseSpace:E AndroidRuntime:E | Out-File -Encoding utf8 $logPath
$logText = Get-Content -Raw $logPath

if ($logText -match "FATAL EXCEPTION|AndroidRuntime.*com\.bykite\.mortisespace") {
    throw "Crash detected in $logPath!"
}

$requiredNeedles = @(
    "joint=zongjiao_corner",
    "joint=dovetail",
    "joint=luban_lock_6",
    "joint=wedged_scarf",
    "joint=song_dougong",
    "joint=cross_half_lap",
    "joint=straight_tenon",
    "xray=true",
    "hint(",
    "blocked=",
    "phase=REASSEMBLY",
    "phase=MASTER_COMPLETE",
    "IMPORT_BLUEPRINT ok=true",
    "EXPORT_ZIP",
    "public=Downloads/MortiseSpace/"
)
foreach ($needle in $requiredNeedles) {
    if ($logText -notmatch [regex]::Escape($needle)) {
        throw "Missing required readback marker in soak_logcat.txt: $needle"
    }
}

$dlList = (& $adb -s $Device shell "ls -la /sdcard/Download/MortiseSpace/" | Out-String).Trim()
$dlPath = Join-Path $OutDir "downloads_listing.txt"
$dlList | Out-File -Encoding utf8 $dlPath
$zipMatches = ([regex]::Matches($dlList, "\.zip")).Count
if ($zipMatches -lt 5) {
    throw "Expected at least 5 exported .zip bundles in /sdcard/Download/MortiseSpace/, found $zipMatches"
}

# Compute PSS statistics
$sortedPss = $pssSamples | Sort-Object
$pssStartMib = [math]::Round($pssSamples[0] / 1024.0, 2)
$pssEndMib = [math]::Round($pssSamples[$pssSamples.Count - 1] / 1024.0, 2)
$pssMinMib = [math]::Round($sortedPss[0] / 1024.0, 2)
$pssMaxMib = [math]::Round($sortedPss[$sortedPss.Count - 1] / 1024.0, 2)
$midIdx = [math]::Floor($sortedPss.Count / 2)
$pssMedMib = [math]::Round($sortedPss[$midIdx] / 1024.0, 2)
$pssDeltaMib = [math]::Round($pssEndMib - $pssStartMib, 2)

$summaryObj = [ordered]@{
    status = "PASS"
    package = $pkg
    device = $Device
    emulator = "PICO Emulator 6.3.0"
    commit = $commitId
    commitShort = $commitShort
    apkSha256 = $apkHash
    apkBytes = $apkBytes
    wallStart = $wallStartIso
    wallEnd = $wallEndIso
    durationSeconds = $totalElapsed
    coldLaunchRecovery = [ordered]@{
        firstPid = $coldPid1
        stoppedCleanly = $true
        relaunchPid = $soakPidStart
    }
    soakPidStart = $soakPidStart
    soakPidEnd = $soakPidEnd
    pidConsistent = ($soakPidStart -eq $soakPidEnd)
    cyclesCompleted = $cycle
    heartbeatSamples = $pssSamples.Count
    pssMib = [ordered]@{
        start = $pssStartMib
        min = $pssMinMib
        median = $pssMedMib
        max = $pssMaxMib
        end = $pssEndMib
        delta = $pssDeltaMib
    }
    exportsTriggered = $exportsCount
    publicDownloadZipCount = $zipMatches
    screenshots = [ordered]@{
        start = @{ file = "01_soak_start.png"; bytes = $shotStartBytes }
        mid15m = @{ file = "02_soak_mid_15m.png"; bytes = $shotMidBytes }
        end30m = @{ file = "03_soak_end_30m.png"; bytes = $shotEndBytes }
    }
    crashes = 0
}
$summaryPath = Join-Path $OutDir "soak_summary.json"
$bt = [string][char]96
$utf8NoBom = New-Object System.Text.UTF8Encoding($false)
[System.IO.File]::WriteAllText($summaryPath, ($summaryObj | ConvertTo-Json -Depth 5), $utf8NoBom)

$reportLines = @(
    "# MortiseSpace 30 分钟模拟器连续稳定性与冷启恢复实测报告"
    ""
    "- **结论**：**PASS（零崩溃、零卡死、全程同 PID、冷启退出重进恢复正常）**"
    "- **测试环境**：PICO Emulator 6.3.0（$bt$Device$bt），未清理共享 logcat，未停止并行作品进程"
    "- **版本与二进制核对**："
    "  - 源码 Commit：$bt$commitId$bt（$bt$commitShort$bt）"
    "  - 受测 APK：${bt}app-debug.apk${bt}（$apkBytes bytes，SHA-256：$bt$apkHash$bt）"
    "  - ${bt}aapt${bt} 清单核验："
    "    $bt$bt${bt}text"
    $aaptSummary
    "    $bt$bt$bt"
    "- **冷启动 → 交互 → 强停 → 重进恢复抽检**："
    "  - 首次冷启动 PID：$bt$coldPid1$bt，完成鲁班锁错向阻挡、提示、改参及 ${bt}.zip${bt} 导出后，执行 ${bt}am force-stop com.bykite.mortisespace${bt} 确认退出；重新启动获得新 PID $bt$soakPidStart$bt，正常复原零崩溃。"
    "- **连续稳态压测指标**："
    "  - 墙钟窗口：$bt$wallStartIso$bt 至 $bt$wallEndIso$bt（**实测连续运行 ${bt}${totalElapsed}s${bt} / $([math]::Round($totalElapsed/60.0, 2)) 分钟**，满足 >=1800s 门禁）"
    "  - 进程一致性：启动 PID $bt$soakPidStart$bt -> 结束 PID $bt$soakPidEnd$bt（全部 **$($pssSamples.Count) 次心跳采样 100% 同 PID**）"
    "  - 动作覆盖：完成 **$cycle 轮全流程循环**，覆盖全部 **7 款经典榫卯**及 **$exportsCount 次原子化 ${bt}.zip${bt} 导出**（${bt}/sdcard/Download/MortiseSpace/${bt} 实存 **$zipMatches 个 ${bt}.zip${bt} 文件**）。"
    "  - 内存曲线（TOTAL PSS）：起始 **${pssStartMib} MiB** -> 最小 **${pssMinMib} MiB** -> 中位数 **${pssMedMib} MiB** -> 峰值 **${pssMaxMib} MiB** -> 结束 **${pssEndMib} MiB**（全程净变化 **${pssDeltaMib} MiB**）。"
    "  - 异常统计：${bt}FATAL EXCEPTION${bt} = ${bt}0${bt}，${bt}AndroidRuntime${bt} 崩溃 = ${bt}0${bt}。"
)
$reportPath = Join-Path $OutDir "SOAK_REPORT.md"
[System.IO.File]::WriteAllText($reportPath, ($reportLines -join "`n") + "`n", $utf8NoBom)

Write-Host "=== [SOAK PASS] ${totalElapsed}s continuous | PID=$soakPidStart | PSS ${pssStartMib}->${pssEndMib} MiB (peak ${pssMaxMib} MiB) | cycles=$cycle | zips=$zipMatches ==="
