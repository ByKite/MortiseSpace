# MortiseSpace · 榫卯工坊

> 【PICO Space Program 2026 参赛作品】面向 PICO OS 6 共享空间的东方参数化榫卯与空间拆装工坊。

## 核心能力

- **纯 Kotlin 参数化木构与防干涉核（`mortisecore`）**
  - 零外部静态 3D 模型依赖，基于非均匀三维网格与 2.5D 棱台复形实时生成封闭 2-流形（Watertight 2-Manifold）木构件。
  - 完整内置 7 款全参数化经典木构：**三通粽角榫**、**半暗燕尾榫**、**六柱鲁班锁**、**楔钉榫**、**宋式微缩斗拱**、**十字穿榫**、**直榫**。
  - 支持 `0.00–0.60 mm` 3D 打印配合公差实时重生成，保证初始零穿模与真实斜面/错层间隙。
  - 内置**三维动态分离轴（Dynamic 3D SAT）轴向扫掠防干涉引擎**：支持沿 `±X / ±Y / ±Z` 精确判定合法抽出路径与卡死位置，错向试抽即时拦截并高亮三维干涉接触区。
- **程序化东方木艺 PBR 材质与 X 光剖切**
  - 纯代码离线合成 256×256 无缝年轮木纹与拉丝金属贴图（**黑胡桃木**、**花梨木**、**枫木**、**拉丝黄铜**），匹配独立粗糙度与金属度。
  - 支持自由爆炸视图、X 光半透外壳 + 金线暗槽轮廓透视、单手拖拽 360° 空间绕看。
- **PICO OS 6 Shared Space 三窗协同**
  - **中窗（`Form.Volumetric`）**：立体木构工作台 + 底部快捷悬浮坞。
  - **左窗（`Form.Planar`）**：榫卯图鉴浏览 + 三维防干涉拆装挑战控制台（带匠师求解提示）。
  - **右窗（`Form.Planar`）**：木料截面/榫长比例/燕尾倾角/打印公差参数工坊、截面力学评估与多零件导出。
- **截面评估（教学简化模型）与实物制造导出**
  - 力学读数基于名义颈部截面与承压几何比值估算，界面与导出文件均就地标注 **「教学简化模型」**，不冒充有限元（FEA）结构认证。
  - 支持一键原子打包 **`.zip` 造物包**（同参数快照封装全部毫米级封闭流形 `.stl` 分件 + 匹配 `.mortise.json` 蓝图 + `README_PRINT.txt`，规范见 [`docs/MORTISE_JSON_SPEC.md`](docs/MORTISE_JSON_SPEC.md)），自动写入系统 `Downloads/MortiseSpace/` 并支持 Android 系统分享另存。

## 本地构建与单测

- 要求：JDK 21、Android SDK 35、`arm64-v8a`、PICO Spatial SDK `6.3.4`。
- 运行纯 Kotlin `mortisecore` 单元测试（40 项）：
  ```bash
  ./gradlew testDebugUnitTest --no-daemon
  ```
- 构建 Debug APK：
  ```bash
  ./gradlew assembleDebug --no-daemon
  ```

## 开源许可

本项目采用 [Apache License 2.0](LICENSE) 开源协议，底层 `mortisecore` 几何核与 `.mortise.json` 蓝图规范欢迎二次开发与教学复用。
