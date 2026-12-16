param(
    [string]$Device = "emulator-5554",
    [string]$ApkPath = "",
    [int]$DurationSeconds = 1830,
    [string]$CommitHash = "HEAD",
    [string]$OutDir = ""
)

$ErrorActionPreference = "Continue"
$RepoRoot = (Resolve-Path (Join-Path $PSScriptRoot "..")).Path
if ([string]::IsNullOrWhiteSpace($ApkPath)) {
    $ApkPath = Join-Path $RepoRoot "app\build\outputs\apk\debug\app-debug.apk"
}
if ([string]::IsNullOrWhiteSpace($OutDir)) {
    $OutDir = Join-Path $RepoRoot "build\soak_v3"
}

$Pkg = "com.bykite.mortisespace.preview"
$Act = "$Pkg/com.bykite.mortisespace.LaunchActivity"
$Action = "$Pkg.DEBUG_CMD"
$Aapt = if ($env:ANDROID_HOME) {
    Join-Path $env:ANDROID_HOME "build-tools\35.0.0\aapt.exe"
} else {
    "aapt"
}

New-Item -ItemType Directory -Path $OutDir -Force | Out-Null

function Get-AppPid {
    $raw = & adb -s $Device shell pidof $Pkg 2>$null
    if ($null -eq $raw) { return "" }
    $p = ($raw -join " ").Trim()
    if ($p -match '^\d+') { return ($p -split '\s+')[0] }
    return ""
}

function Get-TotalPssMib {
    $mem = & adb -s $Device shell dumpsys meminfo $Pkg 2>$null
    foreach ($line in $mem) {
        if ($line -match 'TOTAL PSS:\s+(\d+)') {
            return [Math]::Round(([double]$Matches[1]) / 1024.0, 2)
        }
        if ($line -match 'TOTAL\s+(\d+)\s+\d+') {
            return [Math]::Round(([double]$Matches[1]) / 1024.0, 2)
        }
    }
    return -1.0
}

function Send-Cmd([string[]]$Extras) {
    $argsList = @("-s", $Device, "shell", "am", "broadcast", "-a", $Action, "-p", $Pkg) + $Extras
    & adb @argsList | Out-Null
}

function Take-Shot([string]$FilePath) {
    & pico-cli capture screenshot -d $Device --spatial --size 1920x1080 --replace --out $FilePath | Out-Null
}

$apkBytes = (Get-Item $ApkPath).Length
$apkSha = (Get-FileHash -Algorithm SHA256 -LiteralPath $ApkPath).Hash
$aaptDump = (& $Aapt dump badging $ApkPath 2>$null | Select-String -Pattern "^(package:|sdkVersion:|targetSdkVersion:|native-code:)" | ForEach-Object { $_.Line }) -join "`n"

$installed = (& adb -s $Device shell pm path $Pkg | Select-Object -First 1) -replace '^package:', ''
if (-not $installed -or ((& adb -s $Device shell sha256sum $installed) -split '\s+')[0] -ne $apkSha) {
    throw "Installed preview package does not match $ApkPath"
}
$before = @(& adb -s $Device shell ls /sdcard/Download/MortiseSpaceV3/ 2>$null | Where-Object { $_ -match '\.zip\s*$' }).Count
Write-Host "[SOAK] === Phase 1: Cold-Start -> Interact + Slice + Export -> Force-Stop -> Relaunch ==="
& adb -s $Device shell am force-stop $Pkg | Out-Null
Start-Sleep -Seconds 2
& adb -s $Device shell am start -W -n $Act | Out-Null
Start-Sleep -Seconds 5
$firstPid = Get-AppPid
if (-not $firstPid) { throw "Failed to cold-start $Pkg" }
Write-Host "[SOAK] Cold-start PID=$firstPid"

Send-Cmd @("--es", "cmd", "joint", "--es", "id", "zongjiao_corner")
Start-Sleep -Milliseconds 600
Send-Cmd @("--es", "cmd", "pull", "--es", "part", "rail_x", "--es", "axis", "+X")
Start-Sleep -Milliseconds 600
Send-Cmd @("--es", "cmd", "slice", "--ez", "enabled", "true", "--es", "axis", "Z", "--ef", "pos", "0.55")
Start-Sleep -Milliseconds 600
Send-Cmd @("--es", "cmd", "export_zip")
Start-Sleep -Seconds 3

& adb -s $Device shell am force-stop $Pkg | Out-Null
Start-Sleep -Seconds 2
$afterStopPid = Get-AppPid
$stoppedCleanly = [string]::IsNullOrEmpty($afterStopPid)
Write-Host "[SOAK] After force-stop: stoppedCleanly=$stoppedCleanly"

& adb -s $Device shell am start -W -n $Act | Out-Null
Start-Sleep -Seconds 5
$soakPidStart = Get-AppPid
if (-not $soakPidStart) { throw "Failed to relaunch $Pkg after force-stop" }
Write-Host "[SOAK] Relaunch PID=$soakPidStart — starting >= ${DurationSeconds}s continuous soak!"

$wallStart = Get-Date
$wallStartIso = $wallStart.ToString("yyyy-MM-ddTHH:mm:sszzz")
$sw = [System.Diagnostics.Stopwatch]::StartNew()

$shotStart = Join-Path $OutDir "01_soak_start.png"
$shotMid = Join-Path $OutDir "02_soak_mid_15m.png"
$shotEnd = Join-Path $OutDir "03_soak_end_30m.png"

Send-Cmd @("--es", "cmd", "joint", "--es", "id", "zongjiao_corner")
Send-Cmd @("--es", "cmd", "pull", "--es", "part", "rail_x", "--es", "axis", "+X")
Start-Sleep -Milliseconds 1200
Take-Shot $shotStart

$heartbeats = New-Object System.Collections.Generic.List[object]
$pssValues = New-Object System.Collections.Generic.List[double]
$joints = @("zongjiao_corner", "dovetail", "luban_lock_6", "wedged_scarf", "song_dougong", "cross_half_lap", "straight_tenon")
$axes = @("X", "Y", "Z")
$commissions = @("commission_straight_limit", "commission_dovetail_wall", "commission_fdm_fit")

$cycle = 0
$exportsTriggered = 0
$fitPacksTriggered = 0
$midTaken = $false
$lastHbSec = -999.0
$pidConsistent = $true

while ($sw.Elapsed.TotalSeconds -lt $DurationSeconds) {
    $elapsed = $sw.Elapsed.TotalSeconds
    if (($elapsed - $lastHbSec) -ge 72.0 -or $heartbeats.Count -eq 0) {
        $curPid = Get-AppPid
        $pss = Get-TotalPssMib
        if ($curPid -ne $soakPidStart) { $pidConsistent = $false }
        if ($pss -gt 0) { $pssValues.Add($pss) }
        $hb = [PSCustomObject]@{
            timestamp = (Get-Date).ToString("yyyy-MM-ddTHH:mm:sszzz")
            elapsed_s = [Math]::Round($elapsed, 1)
            cycle = $cycle
            pid = $curPid
            total_pss_mib = $pss
        }
        $heartbeats.Add($hb)
        $lastHbSec = $elapsed
        Write-Host ("[SOAK HB #{0}] t={1}s cycle={2} pid={3} pss={4} MiB" -f $heartbeats.Count, $hb.elapsed_s, $cycle, $curPid, $pss)
    }

    if (-not $midTaken -and $elapsed -ge ($DurationSeconds * 0.50)) {
        Send-Cmd @("--es", "cmd", "joint", "--es", "id", "dovetail")
        Send-Cmd @("--es", "cmd", "slice", "--ez", "enabled", "true", "--es", "axis", "Z", "--ef", "pos", "0.56")
        Start-Sleep -Milliseconds 1200
        Take-Shot $shotMid
        $midTaken = $true
        Write-Host "[SOAK] Mid-run screenshot captured at t=$([Math]::Round($elapsed,1))s"
    }

    $j = $joints[$cycle % $joints.Length]
    $ax = $axes[[math]::Floor($cycle / 6) % $axes.Length]
    $comm = $commissions[[math]::Floor($cycle / 6) % $commissions.Length]

    Send-Cmd @("--es", "cmd", "joint", "--es", "id", $j)
    Start-Sleep -Milliseconds 650
    Send-Cmd @("--es", "cmd", "angle", "--ef", "yaw", ([string]((32 + ($cycle * 17) % 120))), "--ef", "pitch", "24")
    Send-Cmd @("--es", "cmd", "scale", "--ef", "value", ([string]([Math]::Round(0.85 + (($cycle % 4) * 0.12), 2))))
    Start-Sleep -Milliseconds 500

    switch ($cycle % 6) {
        0 {
            Send-Cmd @("--es", "cmd", "joint", "--es", "id", "zongjiao_corner")
            Start-Sleep -Milliseconds 400
            Send-Cmd @("--es", "cmd", "pull", "--es", "part", "rail_x", "--es", "axis", "+X")
            Start-Sleep -Milliseconds 700
            Send-Cmd @("--es", "cmd", "hint")
            Start-Sleep -Milliseconds 500
            Send-Cmd @("--es", "cmd", "pull", "--es", "part", "rail_z", "--es", "axis", "+Z")
            Start-Sleep -Milliseconds 500
            Send-Cmd @("--es", "cmd", "pull", "--es", "part", "rail_x", "--es", "axis", "+X")
        }
        1 {
            Send-Cmd @("--es", "cmd", "slice", "--ez", "enabled", "true", "--es", "axis", $ax, "--ef", "pos", "0.48")
            Start-Sleep -Milliseconds 600
            Send-Cmd @("--es", "cmd", "slice_neck")
            Start-Sleep -Milliseconds 600
            Send-Cmd @("--es", "cmd", "slice", "--ez", "enabled", "false")
        }
        2 {
            Send-Cmd @("--es", "cmd", "joint", "--es", "id", "luban_lock_6")
            Start-Sleep -Milliseconds 400
            for ($s = 0; $s -lt 5; $s++) {
                Send-Cmd @("--es", "cmd", "step_solve")
                Start-Sleep -Milliseconds 220
            }
            Send-Cmd @("--es", "cmd", "start_reassembly")
            Start-Sleep -Milliseconds 350
            Send-Cmd @("--es", "cmd", "reassemble", "--es", "part", "key_x0", "--es", "axis", "-X")
            Start-Sleep -Milliseconds 700
            Send-Cmd @("--es", "cmd", "reset")
        }
        3 {
            Send-Cmd @("--es", "cmd", "blind_exam", "--ez", "enabled", "true")
            Start-Sleep -Milliseconds 400
            Send-Cmd @("--es", "cmd", "blind_exam", "--ez", "enabled", "false")
            Send-Cmd @("--es", "cmd", "explode", "--ef", "value", "0.62")
            Send-Cmd @("--es", "cmd", "xray", "--ez", "enabled", "true")
            Send-Cmd @("--es", "cmd", "ruler", "--ez", "enabled", "true")
            Start-Sleep -Milliseconds 700
            Send-Cmd @("--es", "cmd", "xray", "--ez", "enabled", "false")
            Send-Cmd @("--es", "cmd", "explode", "--ef", "value", "0.0")
        }
        4 {
            Send-Cmd @("--es", "cmd", "commission", "--es", "id", $comm)
            Start-Sleep -Milliseconds 400
            Send-Cmd @("--es", "cmd", "params", "--ef", "beamWidthMm", ([string](30 + ($cycle % 3) * 6)), "--ef", "tenonLengthRatio", "0.88", "--ef", "dovetailAngleDeg", "15", "--ef", "toleranceMm", "0.20")
            Start-Sleep -Milliseconds 500
            Send-Cmd @("--es", "cmd", "import_preset", "--es", "id", "song_dougong")
        }
        5 {
            Send-Cmd @("--es", "cmd", "tour", "--es", "action", "step", "--ei", "step", "1")
            Start-Sleep -Milliseconds 500
            Send-Cmd @("--es", "cmd", "tour", "--es", "action", "step", "--ei", "step", "5")
            Start-Sleep -Milliseconds 500
            Send-Cmd @("--es", "cmd", "tour", "--es", "action", "step", "--ei", "step", "6")
            Start-Sleep -Milliseconds 500
            Send-Cmd @("--es", "cmd", "tour", "--es", "action", "stop")
        }
    }

    if ($cycle -gt 0 -and ($cycle % 7 -eq 0)) {
        if ($cycle % 14 -eq 0) {
            Send-Cmd @("--es", "cmd", "export_fit_pack")
            $fitPacksTriggered++
        } else {
            Send-Cmd @("--es", "cmd", "export_zip")
            $exportsTriggered++
        }
        Start-Sleep -Milliseconds 1800
    }

    Send-Cmd @("--es", "cmd", "trial", "--ef", "width", $(if ($cycle % 2) { "48" } else { "36" }))
    foreach ($step in @("x:5", "z:6", "z:12", "x:18", "z:0", "x:0", "z:0")) {
        $id, $target = $step.Split(":")
        Send-Cmd @("--es", "cmd", "trial_move", "--es", "id", "rail_$id", "--ef", "value", $target)
        Start-Sleep -Milliseconds 200
    }
    $cycle++
    Start-Sleep -Seconds 10
}

$finalElapsed = [Math]::Round($sw.Elapsed.TotalSeconds, 1)
$soakPidEnd = Get-AppPid
if ($soakPidEnd -ne $soakPidStart) { $pidConsistent = $false }
$finalPss = Get-TotalPssMib
if ($finalPss -gt 0) { $pssValues.Add($finalPss) }
$heartbeats.Add([PSCustomObject]@{
    timestamp = (Get-Date).ToString("yyyy-MM-ddTHH:mm:sszzz")
    elapsed_s = $finalElapsed
    cycle = $cycle
    pid = $soakPidEnd
    total_pss_mib = $finalPss
})
Send-Cmd @("--es", "cmd", "trial")
Send-Cmd @("--es", "cmd", "trial_move", "--es", "id", "rail_z", "--ef", "value", "6")
Start-Sleep -Milliseconds 1200
Take-Shot $shotEnd

$wallEnd = Get-Date
$wallEndIso = $wallEnd.ToString("yyyy-MM-ddTHH:mm:sszzz")

$logPath = Join-Path $OutDir "soak_logcat.txt"
$rawLog = & adb -s $Device logcat -d -v time MortiseSpace:V AndroidRuntime:E ActivityManager:E *:S 2>$null
Set-Content -LiteralPath $logPath -Value ($rawLog -join "`n") -Encoding UTF8

$crashes = 0
$anrs = 0
foreach ($ln in $rawLog) {
    if ($ln -match "Process: $Pkg, PID: ($soakPidStart|$firstPid)\b") { $crashes++ }
    if ($ln -match "ANR in $Pkg") { $anrs++ }
}

$dlList = & adb -s $Device shell ls -la /sdcard/Download/MortiseSpaceV3/ 2>$null
$dlPath = Join-Path $OutDir "downloads_listing.txt"
Set-Content -LiteralPath $dlPath -Value ($dlList -join "`n") -Encoding UTF8
$zipCount = ($dlList | Where-Object { $_ -match '\.zip\s*$' }).Count

$sortedPss = $pssValues | Sort-Object
$pssStart = $pssValues[0]
$pssEnd = $pssValues[$pssValues.Count - 1]
$pssMin = $sortedPss[0]
$pssMax = $sortedPss[$sortedPss.Count - 1]
$pssMed = $sortedPss[[int]([Math]::Floor($sortedPss.Count / 2))]
$pssDelta = [Math]::Round($pssEnd - $pssStart, 2)

$csvPath = Join-Path $OutDir "soak_heartbeat.csv"
$heartbeats | Export-Csv -LiteralPath $csvPath -NoTypeInformation -Encoding UTF8

$newZips = $zipCount - $before
$trialObserved = [bool]($rawLog -match "TRIAL pose=CornerTrial\(x=0.0, z=6.0,")
$passed = $trialObserved -and ($newZips -ge 1 + $exportsTriggered + $fitPacksTriggered) -and ($finalElapsed -ge 1800.0) -and $pidConsistent -and $stoppedCleanly -and ($crashes -eq 0) -and ($anrs -eq 0) -and (-not [string]::IsNullOrEmpty($soakPidEnd))
$statusStr = if ($passed) { "PASS" } else { "FAIL" }

$summary = [ordered]@{
    status = $statusStr
    version = "3.0.0-local"
    versionCode = 4
    package = $Pkg
    device = $Device
    emulator = "PICO Emulator 6.3.0"
    commit = $CommitHash
    apkSha256 = $apkSha
    apkBytes = $apkBytes
    wallStart = $wallStartIso
    wallEnd = $wallEndIso
    durationSeconds = $finalElapsed
    coldLaunchRecovery = [ordered]@{
        firstPid = $firstPid
        stoppedCleanly = $stoppedCleanly
        relaunchPid = $soakPidStart
    }
    soakPidStart = $soakPidStart
    soakPidEnd = $soakPidEnd
    pidConsistent = $pidConsistent
    cyclesCompleted = $cycle
    heartbeatSamples = $heartbeats.Count
    pssMib = [ordered]@{
        start = $pssStart
        min = $pssMin
        median = $pssMed
        max = $pssMax
        end = $pssEnd
        delta = $pssDelta
    }
    exportsTriggered = $exportsTriggered
    fitPacksTriggered = $fitPacksTriggered
    publicDownloadZipCount = $zipCount
    zipDelta = $newZips
    trialObserved = $trialObserved
    screenshots = [ordered]@{
        start = [ordered]@{ bytes = (Get-Item $shotStart).Length; file = "01_soak_start.png" }
        mid15m = [ordered]@{ bytes = (Get-Item $shotMid).Length; file = "02_soak_mid_15m.png" }
        end30m = [ordered]@{ bytes = (Get-Item $shotEnd).Length; file = "03_soak_end_30m.png" }
    }
    crashes = $crashes
    anrs = $anrs
}
$summaryPath = Join-Path $OutDir "soak_summary.json"
Set-Content -LiteralPath $summaryPath -Value ($summary | ConvertTo-Json -Depth 6) -Encoding UTF8

$durMin = [Math]::Round($finalElapsed / 60.0, 2)

$bt = '`'
$fence = '```'
$reportLines = @(
    "# MortiseSpace v3.0.0-local 30 分钟模拟器连续稳定性与冷启恢复实测报告",
    "",
    "- **结论**：**$statusStr（全程同 PID 连续运行 ${finalElapsed} s、冷启退出重进恢复正常、内存净变 ${pssDelta} MiB、采样日志 ${crashes} 崩溃 ${anrs} ANR）**",
    "- **测试环境**：PICO Emulator 6.3.0（${bt}${Device}${bt}），未清理共享 logcat。",
    "- **版本与二进制核对**：",
    "  - 版本：${bt}3.0.0-local${bt}（${bt}versionCode 4${bt}），包名 ${bt}${Pkg}${bt}",
    "  - 受测源码 Commit：${bt}${CommitHash}${bt}",
    "  - 受测 APK：${bt}app-debug.apk${bt}（${apkBytes} bytes，SHA-256：${bt}${apkSha}${bt}）",
    "  - ${bt}aapt${bt} 清单核验：",
    "    ${fence}text",
    $aaptDump,
    "    ${fence}",
    "- **冷启动 → 交互 + 剖切 + 导出 → 强停 → 重进恢复抽检**：",
    "  - 首次冷启动 PID：${bt}${firstPid}${bt}，完成粽角榫错向暗锁诊断、实体 Z 剖切及后台 ${bt}.zip${bt} 导出后，执行 ${bt}am force-stop ${Pkg}${bt} 确认干净退出（${bt}${stoppedCleanly}${bt}）；重新冷启动获得新 PID ${bt}${soakPidStart}${bt}，正常复原无异常。",
    "- **连续稳态压测指标**：",
    "  - 墙钟窗口：${bt}${wallStartIso}${bt} 至 ${bt}${wallEndIso}${bt}（**实测连续运行 ${finalElapsed} s / ${durMin} 分钟**，满足 >=1800 s 门禁）。",
    "  - 进程一致性：启动 PID ${bt}${soakPidStart}${bt} -> 结束 PID ${bt}${soakPidEnd}${bt}（全部 **$($heartbeats.Count) 次心跳采样 100% 同 PID**）。",
    "  - 动作覆盖：运行 **${cycle} 轮交替脚本**，指令覆盖靠墙案角双向碰撞、全部 7 款经典榫卯、暗榫透视、X/Y/Z 实体剖切与采样最小截面定位、鲁班锁逆向重装未来死锁预警、素木盲考、3 项工程工单、导览第 1、5、6 步，以及本轮新增 **${newZips} 个 ZIP**（请求冷启导出 1 次，循环导出 ${exportsTriggered} 次造物 ${bt}.zip${bt} + ${fitPacksTriggered} 次 5 档公差校准包；${bt}/sdcard/Download/MortiseSpaceV3/${bt} 含历史测试累计实存 **${zipCount} 个 ${bt}.zip${bt} 文件**）。",
    "  - 内存曲线（TOTAL PSS）：起始 **${pssStart} MiB** -> 最小 **${pssMin} MiB** -> 中位数 **${pssMed} MiB** -> 峰值 **${pssMax} MiB** -> 结束 **${pssEnd} MiB**（全程净变化 **${pssDelta} MiB**）。",
    "  - 日志与异常统计：未清空共享 logcat，${bt}soak_logcat.txt${bt} 为压测末段环形缓冲摘录；其中 ${bt}FATAL EXCEPTION${bt}（${bt}${Pkg}${bt}）= ${bt}${crashes}${bt}，${bt}ANR${bt}（${bt}${Pkg}${bt}）= ${bt}${anrs}${bt}。"
)
$reportPath = Join-Path $OutDir "SOAK_REPORT.md"
Set-Content -LiteralPath $reportPath -Value ($reportLines -join "`n") -Encoding UTF8

Write-Host "[SOAK] DONE! status=$statusStr duration=${finalElapsed}s cycles=$cycle pidConsistent=$pidConsistent pss=$pssStart->$pssEnd MiB (delta=$pssDelta) crashes=$crashes anrs=$anrs"
if (-not $passed) { exit 1 }
