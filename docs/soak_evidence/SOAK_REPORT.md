# MortiseSpace 30 分钟模拟器连续稳定性与冷启恢复实测报告

- **结论**：**PASS（零崩溃、零卡死、全程同 PID、冷启退出重进恢复正常）**
- **测试环境**：PICO Emulator 6.3.0（`emulator-5554`），未清理共享 logcat，未停止并行作品进程
- **版本与二进制核对**：
  - 受测源码 Commit：`05c3366950f845626e2d23f5cf2c7c3384eb67f3`（`05c3366`）
  - 受测 APK：`app-debug.apk`（31,441,630 bytes，SHA-256：`45729A96E3C08996AE525CC1CFFEAE93885AC0F294F7B281B710BD858343FA50`）
  - `aapt` 清单核验：
    ```text
    package: name='com.bykite.mortisespace' versionCode='1' versionName='1.0.0' platformBuildVersionName='15' platformBuildVersionCode='35' compileSdkVersion='35' compileSdkVersionCodename='15'
    sdkVersion:'35'
    targetSdkVersion:'35'
    native-code: 'arm64-v8a'
    ```
- **冷启动 → 交互 → 强停 → 重进恢复抽检**：
  - 首次冷启动 PID：`11017`，完成六柱鲁班锁错向阻挡、3D 提示、改参及 `.zip` 导出后，执行 `am force-stop com.bykite.mortisespace`，确认进程彻底退出；重新启动获得新 PID `11162`，回到默认三通粽角榫合拢态，零崩溃。
- **连续稳态压测指标**：
  - 计时口径区分：
    - 全流程墙钟窗口（含前置冷启恢复抽检）：`2026-12-14T08:54:13+08:00` 至 `2026-12-14T09:25:19+08:00`（合计 `1866 s`）
    - 连续稳态压测计时（新进程 PID `11162` 心跳窗口 `08:54:43` 至 `09:25:24`，Stopwatch 实测 **`1836.7 s` / 30.61 分钟**，满足 ≥1800s 官方门禁）
  - 进程一致性：启动 PID `11162` → 结束 PID `11162`（全部 **27 次心跳采样 100% 同 PID**）
  - 动作覆盖：完成 **75 轮全流程循环**，覆盖全部 **7 款经典榫卯**的切换、实时改参（含燕尾 24° 受限角与 0.00/0.20/0.50 mm 公差）、爆炸展开、分材色 X 光切换、360° 转台旋转、错向零穿模回弹阻挡、3D 翠绿引导提示、逐步通关与通关后锁定检验，以及 **11 次原子化 `.zip` 造物包导出**（`/sdcard/Download/MortiseSpace/` 实存 **16 个 `.zip` 文件**）。
  - 内存曲线（`dumpsys meminfo com.bykite.mortisespace` TOTAL PSS）：起始 **214.65 MiB** → 最小 **209.51 MiB** → 中位数 **223.41 MiB** → 峰值 **231.86 MiB** → 结束 **213.34 MiB**（全程净变化 **-1.31 MiB**，无内存泄漏趋势）。
  - 异常统计：`FATAL EXCEPTION` = `0`，`AndroidRuntime` 崩溃 = `0`。
- **留证清单**：
  - `soak_summary.json`（机器可读汇总）
  - `soak_heartbeat.csv`（27 行逐分钟 PID + PSS 心跳记录）
  - `soak_logcat.txt`（435 行，保留 Android 环形日志缓冲区末尾 `09:18:43–09:25:20` 全 7 款状态回读、X 光、提示、阻挡与 `EXPORT_ZIP` 实录；完整 30.61 分钟逐分钟进程号与内存轨迹见 `soak_heartbeat.csv`）
  - `downloads_listing.txt`（`/sdcard/Download/MortiseSpace/` 实写 `.zip` 列表）
  - `01_soak_start.png`（2,615,848 bytes）、`02_soak_mid_15m.png`（2,468,330 bytes）、`03_soak_end_30m.png`（2,461,878 bytes）
