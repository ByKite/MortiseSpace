# MortiseSpace · 榫卯工坊

> 【PICO Space Program 参赛作品】面向 PICO OS 6 共享空间的参数化中国传统榫卯拆装与造物工坊（v1.1.0）。

三根方材拼出一个直角，外表严丝合缝，拉错方向直接卡死。在 `MortiseSpace` 里，你可以把七款经典中国传统木构悬在眼前，切进「直手抽榫」直接在中窗点选构件沿轴抽拉——顺轴滑出、错向触发零穿模回弹并在真实撞击面上亮起 3D 朱红碰撞接触环；拆完还能一键开启逆向重装挑战双阶星级评分，再拖动截面宽厚、燕尾倾角与 `0.00–0.60 mm` 打印公差，一键打包成对的多零件 `.stl` 与 `.mortise.json` 蓝图写入系统下载目录，也支持把任意 `.mortise.json` 重新导入复原。

![三窗全景：三通粽角榫爆炸视图与 3D 毫米标尺](docs/assets/preview-01-zongjiao-3win.jpg)

| 直手空间抽榫 · 3D 碰撞接触环 | 15 秒导览 · 鲁班锁分材色 X 光 | 逆向重装 · 3D 翠绿引导箭头 | 宋式斗拱 · 蓝图导入与 `.ZIP` 导出 |
| :---: | :---: | :---: | :---: |
| ![直手空间抽榫与 3D 接触环](docs/assets/preview-02-direct-pull-ring.jpg) | ![15 秒导览与分材色 X 光](docs/assets/preview-03-luban6-tour-xray.jpg) | ![逆向重装与 3D 引导箭头](docs/assets/preview-04-reassembly-guide.jpg) | ![宋式斗拱与 ZIP 导出](docs/assets/preview-05-song-dougong-zip.jpg) |

*以上五图均在 PICO Emulator 6.3.0 独享实拍（`2560×1440` 原始画面等比缩略）。*

## 空间三窗布局

应用基于 PICO Spatial SDK `6.3.4` 与 Jetpack Compose 构建，在 `Shared Space` 中并行展开三个窗口，共享同一份参数、选中构件与拆装状态：

- **中央立体木构台（`Form.Volumetric`，`860×880×860 dp`）**：展示程序化黑胡桃、花梨木、枫木与拉丝黄铜木构。底部悬浮坞支持在「旋转观察」与「直手抽榫」间一键切换：旋转模式下可 360° 绕看、拖开爆炸视图、开关分材色 X 光线框（胡桃暖金 / 花梨珊瑚红 / 枫木银白 / 黄铜翠绿）和随参数实时伸缩的 **3D 毫米外廓标尺**；直手模式下可直接点选并沿轴拖拽构件触发 SAT 实时试抽，错向受阻时在精确碰撞法线面上亮起 3D 朱红接触环。悬浮坞另设 **「15 秒导览」** 按钮，一键串起错向红闪接触环、3D 翠绿引导箭头、顺轴抽榫与六柱鲁班锁 X 光透视。
- **左侧图鉴与拆装台（`Form.Planar`，`450×840 dp`）**：收录七款传统木构及历史工艺注释。切入「拆装挑战」后，双列构件卡片与中窗选件实时双向同步，支持直接拖拉或六轴按键试抽；点「3D 提示」会在待动件旁亮起翠绿色引导箭头，点「示范解扣 / 示范装回」可逐件观摩合法锁序。拆解通关后结算 1–3★ 星级，可一键进入 **逆向重装挑战**，由 SAT 防干涉与防死锁校验护航直至双阶大师通关。
- **右侧参数工坊与蓝图窗（`Form.Planar`，`450×840 dp`）**：顶部实时显示当前选中单件的三维毫米尺寸；下方可连续调节木料截面宽度（`20–60 mm`）、榫长比例（`0.45–1.15×`）、燕尾倾角（`6°–24°`，超限时同步标注请求角与实际成形角）和 3D 打印公差（`0.00–0.60 mm`，带 `0.00 / 0.20 / 0.50 mm` 三档快捷预设），并同步更新整体外廓与教学简化截面评估。底部集成 **「打包导出 .ZIP」/「分享 / 另存」** 与 **「导入蓝图 (.mortise.json)」**（剪贴板导入 + 四组经典预设一键还原）。

## 内置七款参数化木构

所有构件均由纯 Kotlin、无外部 3D 模型依赖的 `mortisecore` 实时生成封闭 2-流形网格，不含静态预设模型文件：

| 木构名称 | 构件数 | 默认参数三角面数 | 结构特点与核心拆装逻辑 |
| :--- | :---: | :---: | :--- |
| **三通粽角榫** | 3 | 852 | 三向方材交汇于直角，外表无露榫，须先沿唯一轴抽走主锁纵枨再解横枨与角柱 |
| **半暗燕尾榫** | 2 | 128 | 2.5D 斜壁棱台构造，拉扯方向自锁；错向撞击斜壁时接触环沿斜壁法线精确贴合，超限倾角按剩余卯壁自动收束 |
| **六柱鲁班锁** | 6 | 1496 | 六根开槽方柱三轴互锁，仅一根主锁芯具自由抽出轴，其余五柱均受阻拦截 |
| **楔钉榫** | 3 | 1232 | 两段斜肩对接加拉丝黄铜楔钉销死，须先拔楔钉、再脱横梁，重装时须严格逆序先合梁再插销 |
| **宋式微缩斗拱** | 5 | 860 | 含底座斗心暗榫与多层拱件叠装，需自上而下依序解除咬合 |
| **十字穿榫** | 2 | 88 | 双向半搭缺口对扣，仅沿垂直拼装轴可脱开 |
| **直榫** | 2 | 160 | 经典方榫入卯结构，适合对比不同公差档位与榫长比例对截面余量的影响 |

## 架构与开源复用

```mermaid
flowchart LR
    UI["3 窗 Spatial UI<br/>图鉴与双阶挑战 / 3D 直手木构台 / 参数与蓝图窗"] --> Store["MortiseStudioStore<br/>单源状态 · 双向选件 · 15 秒导览"]
    Store --> Core["mortisecore (纯 Kotlin, 无 Android 依赖)<br/>7 款参数几何 · 3D SAT 与接触法线 · 空间拖拽投影 · 拆装状态机 · 蓝图双向解析 · STL/ZIP"]
    Core --> Render["ProceduralWoodMaterials + 16 槽位实体池<br/>256x256 程序化年轮 PBR · 3D 接触环 · 3D 毫米标尺 · 分材色 X 光"]
    Core --> Export["Downloads/MortiseSpace/*.zip<br/>同快照 .stl + .mortise.json + README_PRINT.txt"]
```

- **纯 Kotlin 几何与碰撞核（`mortisecore`）**：不依赖 Android 运行时，可直接复用在 JVM 或桌面工具链。包含多盒体素与 2.5D 棱台复形构造、三维动态分离轴（SAT）六轴扫掠（`0.002 mm` 判定阈值，受阻回弹严格限定在正反向真实可动余隙内，并返回精确三维接触中心、法线与跨度）、视图拖拽向量向六主轴投影、拆解/逆向重装防死锁状态机与星级评分、以及严格校验的 `MortiseBlueprintImporter`。
- **开放蓝图格式与双向闭环（`mortise.v1`）**：同一次导出将全部分件 `.stl`、匹配的 `.mortise.json` 与 `README_PRINT.txt` 按毫秒时间戳打入同一个 `.zip`，通过 Android 15 `MediaStore.Downloads` 免权限写入系统 `Downloads/MortiseSpace/`，并提供 `FileProvider` 系统分享；剪贴板或预设导入均走严格 JSON 语法与范围校验（拒绝注释、重复键、畸形载荷与越界参数）。格式细则见 [`docs/MORTISE_JSON_SPEC.md`](docs/MORTISE_JSON_SPEC.md)。

## 构建、测试、性能基准与实测边界

### 本地构建、全参数域单测与 JVM 基准

环境要求：JDK 21、Android SDK 35、`arm64-v8a`、PICO Spatial SDK `6.3.4`。应用完全离线运行，无需账号登录。

```bash
# 运行全部 65 项纯 Kotlin / 状态机单元测试（实测耗时 1.684s，0 失败 0 跳过）
./gradlew testDebugUnitTest --no-daemon

# 复现桌面 JVM 内核性能基准并生成 docs/BENCHMARK.md
./gradlew testDebugUnitTest --tests "com.bykite.mortisespace.mortisecore.MortiseBenchmarkTest" "-Dmortise.benchmark.out=$PWD/docs/BENCHMARK.md" --rerun-tasks --no-daemon

# 构建 arm64-v8a Debug / Release APK（minSdk 35 / targetSdk 35）
./gradlew assembleDebug assembleRelease --no-daemon
```

- **65 项 JVM 单元测试（`1.684s` 全绿）**：涵盖 `MortiseCoreTest`（40 项）、`MortiseCoreV11Test`（24 项）与 `MortiseBenchmarkTest`（1 项）。其中全参数域网格扫描覆盖 **7 款木构 × 3 档截面 × 3 档榫长 × 2 档倾角 × 3 档公差 = 378 组参数组合**，全部断言零初始穿模、封闭 2-流形、正有向体积与 BFS 可解；其余测试覆盖斜壁接触法线、六轴拖拽投影、`.mortise.json` 往返导入与畸形输入防崩、拆解/逆向重装全流程与次序死锁拦截。
- **内核 JVM 性能基准（[`docs/BENCHMARK.md`](docs/BENCHMARK.md)）**：桌面 Windows 11 / Java 21.0.8 单线程实测（预热 20 次、采样 60 次），七款木构网格重建 P95 均低于 `0.66 ms`（最重的六柱鲁班锁 6 件 / 1496 面 P50 `0.5650 ms` / P95 `0.6511 ms`），六轴 SAT 扫掠 P95 低于 `0.29 ms`，BFS 求解 P95 低于 `0.18 ms`，原子制造 ZIP 打包 P95 低于 `7.8 ms`。**以上仅为桌面 JVM 内核计算耗时，不含 PICO 头显渲染与合成开销。**

### 模型边界与模拟器稳定性验证

- **力学读数边界**：右侧面板与 `.mortise.json` 中的抗剪截面比、简化抗拉锁止系数与配合建议均就地标注 **`教学简化模型`**，基于名义颈部最小截面积与承压咬合面积的几何比值估算，用于直观对照结构削弱趋势，不替代有限元（FEA）分析或实体破坏试验。
- **运行环境口径**：全部渲染、交互、导入导出与连续运行验证均在 **PICO Emulator 6.3.0**（`emulator-5554`）上完成，未宣称实体头显真机帧率或 3D 打印成品卡尺实测误差。
- **30 分钟连续稳定性回归（v1.1.0）**：在 **PICO Emulator 6.3.0** 上先完成冷启动 → 交互 + 导出 → 强停 → 重进恢复抽检（PID `2422` 干净退出后新启 PID `2630` 正常复原），紧接连续自动运行 **30 分 47 秒（`1847.4 s`）**、完成 **71 轮全七款木构循环**（含改参、爆炸、分材色 X 光、3D 毫米标尺开关、直手错向接触环、3D 提示、拆解与逆向重装全通、预设蓝图导入与 10 次原子 `.zip` 导出）。全部 **26 次心跳采样进程号均为 `2630`**，`TOTAL PSS` 从 `233.51 MiB` 至结束 `227.70 MiB`（最小 `221.59 MiB`，中位数 `226.68 MiB`，峰值 `240.38 MiB`，净变化 `-5.81 MiB`），零崩溃、零卡死。完整实测报告、心跳表、日志与起/中/末三张实拍见 [`docs/soak_evidence/SOAK_REPORT.md`](docs/soak_evidence/SOAK_REPORT.md)。

## 开源协议

本项目基于 [Apache License 2.0](LICENSE) 开源。
