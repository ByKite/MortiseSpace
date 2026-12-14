# MortiseSpace · 榫卯工坊

> 【PICO Space Program 参赛作品】面向 PICO OS 6 共享空间的参数化中国传统榫卯拆装与造物工坊。

三根木料拼出一个直角，外表严丝合缝，拉错方向直接卡死。在 `MortiseSpace` 里，你可以把七款经典中国传统木构悬在眼前，拖开爆炸视图或开启分材色 X 光看清暗槽咬合，按三维防干涉锁序亲手拆解，再调整截面尺寸、燕尾倾角和 `0.00–0.60 mm` 打印公差，一键打包成对的多零件 `.stl` 与 `.mortise.json` 蓝图写入系统下载目录。

![三窗全景：三通粽角榫爆炸视图](docs/assets/preview-01-zongjiao-3win.jpg)

| 分材色编码 X 光透视 | 六柱鲁班锁 · 错向防干涉红闪 | 宋式微缩斗拱 · 原子化 `.ZIP` 导出 |
| :---: | :---: | :---: |
| ![分材色编码 X 光透视](docs/assets/preview-02-color-xray.jpg) | ![六柱鲁班锁防干涉](docs/assets/preview-03-luban6-challenge.jpg) | ![宋式斗拱导出](docs/assets/preview-04-song-dougong-zip.jpg) |

*以上四图均在 PICO Emulator 6.3.0 实拍（`2560×1440` 原始画面等比缩略）。*

## 空间三窗布局

应用基于 PICO Spatial SDK `6.3.4` 与 Jetpack Compose 构建，在 `Shared Space` 中并行展开三个窗口，共享同一份参数与拆解状态：

- **中央立体木构台（`Form.Volumetric`，`860×880×860 dp`）**：悬浮展示黑胡桃、花梨木、枫木与拉丝黄铜材质木构。支持单手拖拽 360° 绕看、爆炸展开、分材色 X 光线框（胡桃暖金 / 花梨珊瑚红 / 枫木银白 / 黄铜翠绿），底部悬浮条提供合拢、X 光、提示与重置快捷操作。
- **左侧图鉴与拆装台（`Form.Planar`，`450×840 dp`）**：切换七款木构并查阅历史渊源；切入「拆装挑战」后，以双列卡片直接选件并沿 `±X / ±Y / ±Z` 六轴试抽。拉错构件或方向会按真实余隙回弹并红闪提示卡死位置；点「提示」会在 3D 木件旁亮起翠绿色空间引导箭头，也可以点「示范」逐件观摩合法解序。
- **右侧参数与造物窗（`Form.Planar`，`450×840 dp`）**：实时拖动截面宽厚（`20–60 mm`）、榫长比例（`0.45–1.15×`）、燕尾倾角（`6°–24°`）和打印公差（`0.00–0.60 mm`，内置 `0.00 / 0.20 / 0.50 mm` 三档预设），同步显示整体毫米外廓尺寸、教学简化截面评估，并一键导出或分享造物包。

## 内置七款参数化木构

所有构件均由纯 Kotlin 无外部 3D 模型依赖的 `mortisecore` 实时生成封闭 2-流形网格，不含静态预设模型文件：

| 木构名称 | 构件数 | 默认参数三角面数 | 结构特点与核心拆解逻辑 |
| :--- | :---: | :---: | :--- |
| **三通粽角榫** | 3 | 852 | 三向方材交汇于直角，外表无露榫，须先沿唯一轴抽走横枨再解角柱 |
| **半暗燕尾榫** | 2 | 128 | 2.5D 斜壁棱台构造，拉扯方向自锁；超限倾角按剩余卯壁自动收束并同时展示请求角与实成角 |
| **六柱鲁班锁** | 6 | 1496 | 六根开槽方柱三轴互锁，仅一根关键锁芯具自由抽出轴，其余五柱均受阻拦截 |
| **楔钉榫** | 3 | 1232 | 两段斜肩对接加拉丝黄铜楔钉销死，须先拔楔钉、再脱横梁（两步通关后自动锁定进度） |
| **宋式微缩斗拱** | 5 | 860 | 含底座斗心暗榫与多层拱件叠装，需自上而下依序解除咬合 |
| **十字穿榫** | 2 | 88 | 双向半搭缺口对扣，仅沿垂直拼装轴可脱开 |
| **直榫** | 2 | 160 | 经典方榫入卯结构，适合对比不同公差档位与榫长比例对截面余量的影响 |

## 架构与开源复用

```mermaid
flowchart LR
    UI["3 窗 Spatial UI<br/>图鉴挑战 / 3D 木构台 / 参数工坊"] --> Store["MortiseStudioStore<br/>单源状态与锁序控制"]
    Store --> Core["mortisecore (纯 Kotlin, 无 Android 依赖)<br/>7 款参数几何 · 3D SAT 扫掠 · BFS 求解 · 简化力学 · STL/ZIP 导出"]
    Core --> Render["ProceduralWoodMaterials + 16 槽位实体池<br/>256x256 程序化年轮 PBR · 分材色 X 光"]
    Core --> Export["Downloads/MortiseSpace/*.zip<br/>同快照 .stl + .mortise.json + README_PRINT.txt"]
```

- **纯 Kotlin 几何与碰撞核（`mortisecore`）**：不依赖 Android 框架，可直接单独引入 JVM 或桌面工程复用。包含多盒体素与 2.5D 棱台复形构造、三维动态分离轴（SAT）六轴扫掠（`0.002 mm` 判定阈值，受阻回弹严格限制在正反向真实可动余隙内，零视觉穿模）、BFS 合法拆解序列求解、以及 ASCII/Binary STL 与 `.mortise.json` 打包器。
- **开放蓝图格式（`mortise.v1`）**：同一次导出将所有分件 `.stl`、匹配的 `.mortise.json` 与 `README_PRINT.txt` 按毫秒时间戳打进同一个 `.zip`，通过 Android 15 `MediaStore.Downloads` 免权限写入系统 `Downloads/MortiseSpace/`，并提供 `FileProvider` 系统分享与另存。字段定义见 [`docs/MORTISE_JSON_SPEC.md`](docs/MORTISE_JSON_SPEC.md)。

## 构建、测试与实测边界

### 本地构建与单元测试

环境要求：JDK 21、Android SDK 35、`arm64-v8a`、PICO Spatial SDK `6.3.4`。应用完全离线运行，无需账号登录。

```bash
# 运行 40 项纯 Kotlin mortisecore 单元测试（实测耗时 0.689s，0 失败 0 跳过）
./gradlew testDebugUnitTest --no-daemon

# 构建 arm64-v8a Debug APK（minSdk 35 / targetSdk 35）
./gradlew assembleDebug --no-daemon
```

40 项 JVM 回归测试覆盖七款木构默认与极限参数角点零初始穿模、封闭 2-流形与正有向体积、BFS 逐步回放全通关、错向必拦截与零穿模回弹夹紧、燕尾受限实成倾角三处一致、原子化 `.zip` 内容完整性、以及通关后防越界锁定。

### 模型边界与验证口径

- **力学读数边界**：右侧面板与 `.mortise.json` 中的抗剪截面比、名义抗拉保持率与配合建议均就地标注 **`教学简化模型`**，基于名义颈部最小截面积与榫肩承压面积的几何比值推算，用于辅助理解“榫过细易断、倾角过小易滑脱”，不替代有限元（FEA）分析或实体破坏试验。
- **运行环境口径**：当前全部渲染、交互、导出与连续运行验证均在 **PICO Emulator 6.3.0**（`emulator-5554`）上完成，未宣称实体头显真机帧率或 3D 打印成品卡尺实测公差。
- **稳定性验证**：在 **PICO Emulator 6.3.0** 上已完成冷启动 → 交互 → 强停 → 重进恢复抽检（PID `11017` 退出后新启 PID `11162` 正常复原），随后连续自动运行 **30 分 36 秒（`1836.7 s`）**、完成 **75 轮全七款木构循环**（含改参、爆炸、X 光、错向拦截、3D 提示、逐步通关与 11 次 `.zip` 导出）。全部 **27 次心跳采样进程号均为 `11162`**，`TOTAL PSS` 从 `214.65 MiB` 至结束 `213.34 MiB`（峰值 `231.86 MiB`，净变化 `-1.31 MiB`），零崩溃、零卡死。完整实测报告、逐分钟心跳表与过滤日志见 [`docs/soak_evidence/SOAK_REPORT.md`](docs/soak_evidence/SOAK_REPORT.md)。

## 开源协议

本项目基于 [Apache License 2.0](LICENSE) 开源。
