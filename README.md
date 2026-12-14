# MortiseSpace · 榫卯工坊 · 见榫

> 【PICO Space Program 参赛作品】面向 PICO OS 6 共享空间的参数化中国传统榫卯拆装、剖切与造物工坊（v2.0.0）。

三根方材拼出一个严丝合缝的直角，外面看不到一颗钉子，也看不出暗槽藏在哪里。拉错方向，木料纹丝不动。在 `MortiseSpace` v2.0 里，你可以把七款纯代码生成的中国传统木构悬在眼前直接上手拉：拉错的瞬间，外层遮挡木料退成半透明轮廓，内部真正顶死运动的暗榫接触面亮起朱红多边形和 3D 悬浮诊断牌，直接标明是谁卡住了你、接触面多大、先抽哪一件。想看内部咬合，可以沿 X / Y / Z 轴把木料实时剖开，剖面会自动封口并绘出同心年轮；拆完还能切入逆向重装、开启不带颜色提示的「素木盲考」，或照着工程工单调好壁厚与公差，一键打包多零件 `.stl`、1:1 放样剖面图 `.svg` 和 5 档 FDM 打印公差校准包。

![三通粽角榫暗榫透视：拉错方向自动透明外层并标出内部精确接触面与 3D 诊断牌](docs/assets/preview-01-zongjiao-darklock.jpg)

| 实时 Z 轴实体剖切 · 同心年轮端面 | 六柱鲁班锁逆向重装 · 一步之后死锁预警 | 纯净结构折线 X 光 · 3D 毫米标尺 | 宋式微缩斗拱 · 朝上 U 口散斗与 PBR 2.0 | 工程造物工单 · 5 档公差 STL 打包 |
| :---: | :---: | :---: | :---: | :---: |
| ![半暗燕尾榫实体剖切与年轮](docs/assets/preview-02-dovetail-slice-cap.jpg) | ![鲁班锁未来死锁琥珀幽灵预警](docs/assets/preview-03-luban6-future-deadlock.jpg) | ![六柱鲁班锁纯净折线 X 光](docs/assets/preview-04-luban6-crease-xray.jpg) | ![宋式微缩斗拱正口散斗](docs/assets/preview-05-song-dougong-upright.jpg) | ![工程工单验收与 5 档公差导出](docs/assets/preview-06-commissions-fitpack.jpg) |

*以上六图均在 PICO Emulator 6.3.0 居中独享实拍（`2560×1440` 原始画面等比缩略）。*

## 空间三窗布局

应用基于 PICO Spatial SDK `6.3.4` 与 Jetpack Compose 构建，在 `Shared Space` 里并排展开三个窗口，共享同一份参数、选中构件与拆装状态，同时遵循 PICO OS 6 规范配置了 3D 分层 SDF 立体桌面图标：

- **中央立体木构台（`Form.Volumetric`，`900×880×900 dp`）**：用程序化 PBR 2.0 材质（反照率、微浮雕法线、木孔粗糙度与暗槽环境遮蔽）画出黑胡桃、花梨木、枫木和拉丝黄铜，并支持双指捏合缩放（`0.65×–1.85×`）与 3D 空间木作拟音（48 kHz 纯 Kotlin 模态合成 5 种木/铜音效，绑定至中央木构实体）。切到「直手抽榫」后，直接在中窗点选构件沿轴拖动：顺轴滑出，错向在真实微动余隙内平缓弹回，同时启动「见榫透视」——外层木料半透明化，精确裁剪的朱红接触多边形、法线箭头和面向视线的 3D 悬浮诊断牌当场标出暗锁位置。底部悬浮坞另提供 **「15 秒导览」**（6 拍串演见榫透视、实体剖切、解锁、未来死锁预警与折线 X 光）和随参数伸缩的 **3D 毫米外廓标尺**。
- **左侧「识榫 / 解榫 / 造榫」主工作台（`Form.Planar`，`420×820 dp`）**：
  - **识榫**：浏览七款传统木构、历史工艺出处，调节爆炸分解、纯净折线 X 光（只绘二面角大于 25° 的结构棱线，去掉杂乱体素对角线）与实时剖切。
  - **解榫**：双列构件卡片与中窗选件双向同步，支持直接拖拉或六轴试抽；可开启 **「素木盲考」** 隐藏黄铜主锁的材质配色提示，纯靠结构判断解扣顺序；使用「示范解扣」后按演练计分，防止借示范刷三星。拆完可一键进入 **逆向重装**，若抢先插回主锁芯导致其余木件日后无法装入，系统会触发 **「一步之后死锁预警」**，把将被永久锁死的构件标成琥珀色半透明幽灵。通关星级与静音偏好会通过本地 `SharedPreferences` 持久化保存。
  - **造榫**：内置三项真实尺寸约束的工程工单（承重直榫达标、燕尾止脱壁厚阀、FDM 可打印粽角），实时逐项核验并支持一键导出 **5 档打印公差校准套装**（`0.10 / 0.15 / 0.20 / 0.25 / 0.30 mm` 完整分件 STL + `calibration.csv`）。
- **右侧参数工坊、实体剖切与造物窗（`Form.Planar`，`420×820 dp`）**：顶部实时同步选中单件的毫米包围盒；下方连续调节木料截面宽度（`20–60 mm`）、榫长比例（`0.45–1.15×`）、燕尾倾角（`6°–24°`，触发最小卯壁保护时并列显示请求角与实成角）及 3D 打印公差（`0.00–0.60 mm`）。中段提供 **X / Y / Z 实时实体剖切滑块** 与 **「最薄颈部」** 一键定位，同步刷新实测剖切截面积与教学简化力学读数。底部后台异步执行 **「打包导出 .ZIP」**（同一份快照内包含全部封闭流形 `.stl`、`.mortise.json`、`section_1to1.svg` 1:1 放样剖面图与打印说明）和 **「导入蓝图 (.mortise.json)」**（支持剪贴板导入与 4 组预设一键还原）。

## 内置七款参数化木构

所有构件均由无 Android 依赖的纯 Kotlin 几何核 `mortisecore` 实时生成封闭 2-流形网格，不打包静态模型文件：

| 木构名称 | 构件数 | 默认参数三角面数 | 结构特点与核心拆装逻辑 |
| :--- | :---: | :---: | :--- |
| **三通粽角榫** | 3 | 852 | 三向方材交汇于直角，外表不露榫；须先沿 `+Z` 抽走主锁纵枨，再解横枨与角柱 |
| **半暗燕尾榫** | 2 | 128 | 严格平行斜壁与恒定法向间隙的 2.5D 棱台构造，拉扯方向自锁；超限倾角按安全卯壁自动收束 |
| **六柱鲁班锁** | 6 | 1496 | 六根开槽方柱三轴互锁，只有一根主锁芯有自由抽出轴；逆向重装时抢先装主锁芯会触发未来死锁预警 |
| **楔钉榫** | 3 | 1232 | 两段斜肩对接加拉丝黄铜楔钉销死，须先拔楔钉再脱横梁，重装则必须先合梁再插销 |
| **宋式微缩斗拱** | 5 | 924 | 参照《营造法式》斗口结构修正双散斗为正立朝上 U 形耳口，须自上而下逐层卸下华拱、散斗与泥道拱 |
| **十字穿榫** | 2 | 88 | 双向半搭缺口对扣，仅沿垂直拼装轴可脱开 |
| **直榫** | 2 | 160 | 经典方榫入卯结构，适合对比不同榫长比例和打印间隙对最小受力截面的影响 |

## 架构、开源扩展与配套文档

```mermaid
flowchart LR
    UI["3 窗 Spatial UI<br/>识榫·解榫·造榫 / 3D 直手木构台 / 参数·剖切·造物窗"] --> Store["MortiseStudioStore<br/>单源状态 · 60Hz 相机分离 · 后台 IO 导出 · 进度持久化"]
    Store --> Core["mortisecore (纯 Kotlin, 无 Android 依赖)<br/>JointRegistry + 7 款木构 · 3D SAT 接触多边形 · X/Y/Z 实体剖切 · 约束图与死锁诊断 · 48kHz 木作合成 · STL/SVG/ZIP"]
    Core --> Render["ProceduralWoodMaterials + 16 槽位实体池<br/>后台预热 PBR 2.0 · 同心年轮封口 · 纯净折线管 · 3D LookAt 诊断牌 · 空间木音锚点"]
    Core --> Export["Downloads/MortiseSpace/*.zip<br/>同快照 .stl + .mortise.json + section_1to1.svg + 5 档公差校准包"]
```

- **纯 Kotlin 内核与开放注册表（`mortisecore`）**：不依赖 Android 框架，可直接编进桌面 JVM 或 CAD 工具。通过 `JointRegistry` 和 `MortiseVoxelGrid`（`mortiseGrid { ... }`）DSL，写大约 40 行代码即可注册新木构，并自动接入 3D 渲染、六轴 SAT 拆装、实体剖切和 STL 导出。接入步骤见 [`docs/ADD_A_JOINT.md`](docs/ADD_A_JOINT.md)。
- **蓝图规范与示例库**：开放 `mortise.v1` JSON 格式细则见 [`docs/MORTISE_JSON_SPEC.md`](docs/MORTISE_JSON_SPEC.md)；[`examples/blueprints/`](examples/blueprints/) 附带 4 份通过校验的示范蓝图（明式紧凑粽角、FDM 0.20mm 燕尾、鲁班锁素木盲考、微缩斗拱），可直接粘贴进应用复原。
- **教学与制造文档**：面向中小学与高校劳动/设计课的 45 分钟教案见 [`docs/TEACHER_GUIDE.md`](docs/TEACHER_GUIDE.md)；实体 FDM 3D 打印验收记录模板见 [`docs/PRINT_VALIDATION.md`](docs/PRINT_VALIDATION.md)。

## 构建、测试、流形审计与实测边界

环境要求：JDK 17 或 JDK 21、Android SDK 35、`arm64-v8a`、PICO Spatial SDK `6.3.4`。应用 100% 离线运行，无网络权限，无需登录。

```bash
# 1. 运行全部 78 项 JVM 单元测试（0 失败 0 跳过，含 378 组离散参数组合扫描）
./gradlew testDebugUnitTest --no-daemon

# 2. 复现桌面 JVM 内核性能基准并刷新 docs/BENCHMARK.md
./gradlew testDebugUnitTest --tests "com.bykite.mortisespace.mortisecore.MortiseBenchmarkTest" \
  "-Dmortise.benchmark.out=$PWD/docs/BENCHMARK.md" --rerun-tasks --no-daemon

# 3. 导出全部 7 款默认制造包（23 件）+ 2 套 5 档校准包（25 件）并用独立 Python 脚本做半边 2-流形审计
./gradlew testDebugUnitTest --tests "com.bykite.mortisespace.mortisecore.MortiseCoreV20Test.exportAllJointsAndFitPacksForExternalTopologyAudit" \
  "-Dmortise.stl.audit.dir=$PWD/build/stl_audit" --rerun-tasks --no-daemon
python scripts/verify_stl_watertight.py build/stl_audit --report docs/STL_TOPOLOGY_REPORT.md

# 4. 构建 arm64-v8a Debug / Release APK（minSdk 35 / targetSdk 35，已验证 JDK 17 通过）
./gradlew assembleDebug assembleRelease --no-daemon
```

- **78 项 JVM 单元测试全通过**：包括 `MortiseCoreTest`（40 项）、`MortiseCoreV11Test`（24 项，含 **7 款木构 × 截面/榫长/倾角/公差 = 378 组离散参数组合扫描**）、`MortiseCoreV20Test`（13 项，覆盖宋式散斗正口验证、燕尾平行斜壁恒定间隙、实体剖切封口与最薄颈部、精确接触多边形面积、约束图暗锁诊断、未来死锁预警、示范防刷星、纯 Kotlin 48 kHz 音效合成、工程工单验收、5 档校准包、SVG 剖面图与 `JointRegistry` 扩展注册）以及 `MortiseBenchmarkTest`（1 项）。
- **独立 Python STL 水密流形审计（[`docs/STL_TOPOLOGY_REPORT.md`](docs/STL_TOPOLOGY_REPORT.md)）**：对 7 款默认制造包（23 件）和 2 套 5 档公差校准包（25 件）共计 **48 个 STL 网格（9,780 个三角面）** 做独立半边拓扑校验，**48/48 全部通过**：`open_edges = 0`、`non_manifold_edges = 0`、`flipped_windings = 0`，有向体积全正，且随 `0.10 → 0.30 mm` 公差递增呈严格单调收缩。
- **桌面 JVM 内核性能基准（[`docs/BENCHMARK.md`](docs/BENCHMARK.md)）**：Windows 11 / Java 21.0.8 单线程实测（预热 20 次、采样 60 次）：七款木构网格重建 P95 `< 1.29 ms`（最重的六柱鲁班锁 6 件 / 1,496 面 P50 `0.8934 ms` / P95 `1.2812 ms`），六轴 SAT 扫掠 P95 `< 0.30 ms`，实时实体 Z 剖切封口 P95 `< 0.30 ms`，BFS 求解 P95 `< 0.37 ms`，单次序列化 ZIP+SVG 造物包 P95 `< 12.4 ms`。**以上为桌面 JVM 纯内核计算耗时，不含 PICO 头显渲染与合成开销。**
- **力学口径与运行环境声明**：右侧力学指标与导出 JSON 均就地标注 **`教学简化模型（非有限元 FEA）`**，基于颈部最小截面积与咬合面积几何比值估算，不替代工程有限元仿真或破坏试验。所有渲染、空间音频绑定、交互、导出与稳定性数据均采自 **PICO Emulator 6.3.0**（`emulator-5554`），未宣称实体头显帧率；实体 3D 打印卡尺测量表已备于 [`docs/PRINT_VALIDATION.md`](docs/PRINT_VALIDATION.md)，待线下阶段完成实机打印后补录。
- **30 分钟连续稳定性与冷启恢复实测（v2.0.0）**：使用仓库同款压测脚本 [`scripts/soak_30min_emu.ps1`](scripts/soak_30min_emu.ps1) 在 **PICO Emulator 6.3.0** 上先完成冷启动（`PID 23175`）→ 粽角榫暗锁诊断 + Z 剖切 + 后台 `.zip` 导出 → `am force-stop` 干净退出 → 重新启动（`PID 23329`）复原抽检，随后连续自动运行 **30 分 40.5 秒（`1840.5 s`）**、完成 **97 轮全七款木构循环**（含暗榫透视、X/Y/Z 实体剖切与最薄颈部定位、鲁班锁逆向重装未来死锁预警、素木盲考、三项设计工单、6 拍导览，以及本轮新增 **13 个** `.zip` 异步导出：7 次普通 `.zip` + 6 次 5 档公差校准包；公域 `Downloads/MortiseSpace/` 含历史测试累计实存 47 个 `.zip`）。全部 **25 次心跳采样 100% 同 PID `23329`**，`TOTAL PSS` 从 `237.20 MiB` 到结束 `232.51 MiB`（最小 `231.86 MiB`、中位数 `235.38 MiB`、峰值 `249.73 MiB`、净变化 **`-4.69 MiB`**），压测结束采集的共享 logcat 环形缓冲末段摘录（`18:31:29–18:35:46`，337 行，未清理共享日志）中 `FATAL EXCEPTION` 与 `ANR` 均为 0。完整实测报告、心跳表、日志摘录与起/中/末三张实拍见 [`docs/soak_evidence/SOAK_REPORT.md`](docs/soak_evidence/SOAK_REPORT.md)。

## 开源协议

本项目基于 [Apache License 2.0](LICENSE) 开源。
