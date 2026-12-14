# MortiseSpace 30 分钟模拟器连续稳定性与冷启恢复实测报告

- **结论**：**PASS（零崩溃、零卡死、全程同 PID、冷启退出重进恢复正常）**
- **测试环境**：PICO Emulator 6.3.0（`emulator-5554`），未清理共享 logcat，未停止并行作品进程
- **版本与二进制核对**：
  - 源码 Commit：`e4314efddea6927a5a153e63f257ae4aed45a505`（`e4314ef`）
  - 受测 APK：`app-debug.apk`（31257801 bytes，SHA-256：`DED872BF025002E07A5D4CD9482137EB1F2401C723805DE938C8255DCF771955`）
  - `aapt` 清单核验：
    ```text
package: name='com.bykite.mortisespace' versionCode='2' versionName='1.1.0' platformBuildVersionName='15' platformBuildVe
rsionCode='35' compileSdkVersion='35' compileSdkVersionCodename='15'
sdkVersion:'35'
targetSdkVersion:'35'
native-code: 'arm64-v8a'
    ```
- **冷启动 → 交互 → 强停 → 重进恢复抽检**：
  - 首次冷启动 PID：`2422`，完成鲁班锁错向阻挡、提示、改参及 `.zip` 导出后，执行 `am force-stop com.bykite.mortisespace` 确认退出；重新启动获得新 PID `2630`，正常复原零崩溃。
- **连续稳态压测指标**：
  - 墙钟窗口：`2026-12-14T12:15:05+08:00` 至 `2026-12-14T12:46:19+08:00`（**实测连续运行 `1847.4s` / 30.79 分钟**，满足 >=1800s 门禁）
  - 进程一致性：启动 PID `2630` -> 结束 PID `2630`（全部 **26 次心跳采样 100% 同 PID**）
  - 动作覆盖：完成 **71 轮全流程循环**，覆盖全部 **7 款经典榫卯**及 **10 次原子化 `.zip` 导出**（`/sdcard/Download/MortiseSpace/` 实存 **30 个 `.zip` 文件**）。
  - 内存曲线（TOTAL PSS）：起始 **233.51 MiB** -> 最小 **221.59 MiB** -> 中位数 **226.68 MiB** -> 峰值 **240.38 MiB** -> 结束 **227.7 MiB**（全程净变化 **-5.81 MiB**）。
  - 异常统计：`FATAL EXCEPTION` = `0`，`AndroidRuntime` 崩溃 = `0`。
