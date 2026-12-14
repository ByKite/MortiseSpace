# MortiseSpace v2.0.0 30 分钟模拟器连续稳定性与冷启恢复实测报告

- **结论**：**PASS（全程同 PID 连续运行 1840.5 s、冷启退出重进恢复正常、内存净降 4.69 MiB、采样日志 0 崩溃 0 ANR）**
- **测试环境**：PICO Emulator 6.3.0（`emulator-5554`），未清理共享 logcat，在独占持有 `emu-lock.ps1` 令牌下使用 [`scripts/soak_30min_emu.ps1`](../../scripts/soak_30min_emu.ps1) 执行。
- **版本与二进制核对**：
  - 版本：`2.0.0`（`versionCode 3`），包名 `com.bykite.mortisespace`
  - 冻结受测源码 Commit：`d2e3a7b89d14bf16f8f96e4dcd73bb064651582a`（与后续文档更新提交之间 `app/` 与 `gradle/` 差异为空）
  - 受测 APK：`app-debug.apk`（`32,539,404 bytes`，SHA-256：`5F8E9D935C5065345EE0CB0D94A7E7F0CD7797DB122684437E627A89CEBC19C8`）
  - `aapt` 清单核验：
    ```text
    package: name='com.bykite.mortisespace' versionCode='3' versionName='2.0.0' platformBuildVersionName='15' platformBuildVersionCode='35' compileSdkVersion='35' compileSdkVersionCodename='15'
    sdkVersion:'35'
    targetSdkVersion:'35'
    native-code: 'arm64-v8a'
    ```
- **冷启动 → 交互 + 剖切 + 导出 → 强停 → 重进恢复抽检**：
  - 首次冷启动 PID：`23175`，完成粽角榫错向暗锁诊断、实体 Z 剖切及后台 `.zip` 导出后，执行 `adb -s emulator-5554 shell am force-stop com.bykite.mortisespace` 确认干净退出（`stoppedCleanly = true`）；重新冷启动获得新 PID `23329`，正常复原无异常。
- **连续稳态压测指标**：
  - 墙钟窗口：`2026-12-14T18:05:03+08:00` 至 `2026-12-14T18:35:50+08:00`（**实测连续运行 `1840.5 s` / 30.68 分钟**，满足 ≥1800 s 门禁）。
  - 进程一致性：启动 PID `23329` → 结束 PID `23329`（全部 **25 次心跳采样 100% 同 PID**，详表见 `soak_heartbeat.csv`）。
  - 动作覆盖：完成 **97 轮全流程循环**，覆盖全部 **7 款经典榫卯**、暗榫透视、X/Y/Z 实体剖切与最薄颈部定位、鲁班锁逆向重装未来死锁预警、素木盲考、3 项工程工单、6 拍导览，以及本轮新增 **13 次后台异步导出**（7 次造物 `.zip` + 6 次 5 档 FDM 公差校准包，可在 `downloads_listing.txt` 按 `18:05–18:35` 时间戳核对；`/sdcard/Download/MortiseSpace/` 含历史测试累计实存 **47 个 `.zip` 文件**）。
  - 内存曲线（`TOTAL PSS`）：起始 **237.20 MiB** → 最小 **231.86 MiB** → 中位数 **235.38 MiB** → 峰值 **249.73 MiB** → 结束 **232.51 MiB**（全程净变化 **`-4.69 MiB`**）。
  - 日志与异常口径：因未清空模拟器共享 logcat，`soak_logcat.txt` 留存压测末段环形缓冲实录（`18:31:29` 至 `18:35:46`，共 337 行，含 69 次 `WOOD_AUDIO ... spatial=true` 与异步导出日志）；其中 `FATAL EXCEPTION`（`com.bykite.mortisespace`）= `0`，`ANR`（`com.bykite.mortisespace`）= `0`。全程 30.68 分钟进程存活与内存稳定性由 `soak_heartbeat.csv`（25 次等距心跳）与 `01_soak_start.png` / `02_soak_mid_15m.png` / `03_soak_end_30m.png` 三阶段实拍共同佐证。
