# 如何用 30 行代码新增一款榫卯（`JointRegistry` 扩展指南）

`MortiseSpace` v2.0.0 将纯 Kotlin 几何、SAT 轴向扫描、暗锁因果图、实心剖切与流形 STL 导出全部收拢在零 Android 依赖的 `com.bykite.mortisespace.mortisecore` 包中，并对外开放了 **`mortiseGrid(...)`** 体素构造原语与 **`JointRegistry`** 注册表。

任何开发者新增一款自定义木构，都会**自动继承**：
- 封闭 2-流形边界检验（`MeshValidator`）与严格 `toleranceMm` 打印公差缩进；
- 6 轴 SAT 防穿透阻挡 + 精确接触多边形 `ContactPatch` + 暗榫透视；
- 自动解榫路径求解（`InterferenceEngine.solveDisassembly`）与逆向重装死锁预警（`AssemblyConstraintGraph`）；
- X / Y / Z 实时实体剖切、端面年轮封口与截面积计算（`SectionAnalyzer`）；
- 多件 ASCII STL + `.mortise.json` + 1:1 剖面 SVG 打包导出（`MortiseExporter`）。

---

## 30 行注册一款自定义“十字搭接半榫”

```kotlin
import com.bykite.mortisespace.mortisecore.*

fun registerCrossLapJoint() {
    JointRegistry.register(
        CustomJointDescriptor(
            id = "custom_cross_lap",
            displayNameZh = "十字半搭榫",
            displayNameEn = "Cross Half-Lap Joint",
            eraTag = "自定义扩展 · 梁架平交",
            craftNote = "两根木料各锯去一半厚度十字相搭，沿 Y 轴可无损拆装。",
        ) { params ->
            val w = params.beamWidthMm
            val half = w * 0.5f
            val arm = w * (0.85f + 0.45f * params.tenonLengthRatio)

            // 1) 在粗网格上用整数编号声明每个体素的归属件（0 = 空，自动插入 toleranceMm 间隙）
            val grid = mortiseGrid(
                coarseXs = floatArrayOf(-arm, -half, half, arm),
                coarseYs = floatArrayOf(-half, 0f, half),
                coarseZs = floatArrayOf(-arm, -half, half, arm),
                toleranceMm = params.toleranceMm,
            ) { ix, iy, iz ->
                val inBeamX = iz == 1
                val inBeamZ = ix == 1
                when {
                    inBeamX && inBeamZ -> if (iy == 0) 1 else 2
                    inBeamX -> 1
                    inBeamZ -> 2
                    else -> 0
                }
            }

            // 2) 自动导出每件的封闭流形网格、碰撞凸包与腔体 uv1
            val partX = grid.buildPart(
                ownerId = 1,
                id = "beam_x",
                displayNameZh = "黑胡桃·下搭横梁",
                roleZh = "下层受托梁",
                species = WoodSpecies.BLACK_WALNUT,
                grainAxis = GrainAxis.X,
                explodeDirection = Vec3f(0f, -1f, 0f),
                explodeDistanceMm = w * 1.1f,
            )
            val partZ = grid.buildPart(
                ownerId = 2,
                id = "beam_z",
                displayNameZh = "拉丝黄铜·上扣纵梁",
                roleZh = "上层可抽键梁",
                species = WoodSpecies.BRUSHED_BRASS,
                grainAxis = GrainAxis.Z,
                explodeDirection = Vec3f(0f, 1f, 0f),
                explodeDistanceMm = w * 1.1f,
            )

            grid.buildAssembly(
                parts = listOf(partX, partZ),
                params = params,
                minWallThicknessMm = half,
            )
        },
    )
}
```

---

## 写完立刻跑 4 项自动化体检

在 `app/src/test/java/com/bykite/mortisespace/mortisecore/` 中添加测试：

```kotlin
val asm = JointRegistry.generate("custom_cross_lap", JointParams(beamWidthMm = 36f, toleranceMm = 0.20f))
requireNotNull(asm)

// 1. 封闭 2-流形 & 正体积检验
for (part in asm.parts) {
    val report = MeshValidator.validate(part.mesh)
    assertTrue(report.isValidClosedManifold && report.signedVolumeMm3 > 0.0)
}

// 2. 初始零穿透检验
assertTrue(InterferenceEngine.findInitialOverlaps(asm).isEmpty())

// 3. 必有合法无死局拆解链
assertNotNull(InterferenceEngine.solveDisassembly(asm))

// 4. 实时剖切与流形 STL 导出检验
val slice = SectionAnalyzer.sliceAssembly(asm, SliceAxis.Y, 0.50f)
assertTrue(slice.totalSectionAreaMm2 > 0f)
```

随后运行独立 Python 半边流形审计脚本，即可把新木构直接送进 Bambu Studio / PrusaSlicer 打印：

```bash
python scripts/verify_stl_watertight.py path/to/exported_bundle.zip
```
