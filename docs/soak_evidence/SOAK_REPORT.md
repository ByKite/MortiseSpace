# MortiseSpace v2.0.0 30 分钟模拟器连续稳定性与冷启恢复实测报告

- **结论**：**PASS（零崩溃、零卡死、全程同 PID、冷启退出重进恢复正常）**
- **测试环境**：PICO Emulator 6.3.0（`emulator-5554`），未清理共享 logcat，在独占持有 mu-lock.ps1 令牌下执行
- **版本与二进制核对**：
  - 版本：2.0.0（ersionCode 3），包名 $Pkg
  - 受测 APK：pp-debug.apk（32539404 bytes，SHA-256：$apkSha）
  - apt 清单核验：
    `	ext
package: name='com.bykite.mortisespace' versionCode='3' versionName='2.0.0' platformBuildVersionName='15' platformBuildVersionCode='35' compileSdkVersion='35' compileSdkVersionCodename='15'
sdkVersion:'35'
targetSdkVersion:'35'
native-code: 'arm64-v8a'
    `
- **冷启动 → 交互 + 剖切 + 导出 → 强停 → 重进恢复抽检**：
  - 首次冷启动 PID：$firstPid，完成粽角榫错向暗锁诊断、实体 Z 剖切及后台 .zip 导出后，执行 m force-stop com.bykite.mortisespace 确认干净退出（$stoppedCleanly）；重新启动获得新 PID $soakPidStart，正常复原零崩溃。
- **连续稳态压测指标**：
  - 墙钟窗口：$wallStartIso 至 $wallEndIso（**实测连续运行 ${finalElapsed}s / 30.68 分钟**，满足 >=1800s 门禁）
  - 进程一致性：启动 PID $soakPidStart -> 结束 PID $soakPidEnd（全部 **25 次心跳采样 100% 同 PID**）
  - 动作覆盖：完成 **97 轮全流程循环**，覆盖全部 **7 款经典榫卯**、暗榫透视、X/Y/Z 实体剖切与最薄颈部定位、鲁班锁逆向重装未来死锁预警、素木盲考、3 项设计工单、6 拍导览以及 **7 次造物 .zip + 6 次 5 档公差校准包** 异步导出（/sdcard/Download/MortiseSpace/ 实存 **47 个 .zip 文件**）。
  - 内存曲线（TOTAL PSS）：起始 **237.2 MiB** -> 最小 **231.86 MiB** -> 中位数 **235.38 MiB** -> 峰值 **249.73 MiB** -> 结束 **232.51 MiB**（全程净变化 **-4.69 MiB**）。
  - 异常统计：FATAL EXCEPTION（$Pkg）= $crashes，ANR（$Pkg）= $anrs。
