# `.mortise.json` 参数蓝图格式说明（`mortise.v1`）

`MortiseSpace · 榫卯工坊` 导出的每个 `.zip` 造物包里，除了各构件的毫米级 `.stl` 文件，还会附带一份同快照生成的 `.mortise.json`。它记录这组榫卯的参数、分件清单、合法拆解顺序和教学简化截面估算，方便外部脚本解析、课件复用或直接对照切片打印。

## 示例与字段说明

以下为三通粽角榫默认参数（`36 mm / 0.85× / 14° / 0.20 mm`）的导出结构示例，各分件顶点数与三角面数按实际生成网格实时写入：

```json
{
  "schema": "mortise.v1",
  "generator": "MortiseSpace mortisecore",
  "units": "mm",
  "jointType": "zongjiao_corner",
  "displayNameZh": "三通粽角榫",
  "displayNameEn": "Zongjiao Three-Way Corner",
  "params": {
    "beamWidthMm": 36.000,
    "tenonLengthRatio": 0.850,
    "dovetailAngleDeg": 14.000,
    "effectiveDovetailAngleDeg": 14.000,
    "toleranceMm": 0.200
  },
  "mechanicsEvaluation": {
    "modelTag": "教学简化模型",
    "disclaimerZh": "教学简化模型（基于名义颈部截面与承压几何比值估算，非有限元 FEA 仿真）",
    "nominalSectionAreaMm2": 1296.00,
    "criticalNeckAreaMm2": 278.48,
    "bearingAreaMm2": 1152.00,
    "shearSectionRatio": 0.215,
    "tensileRetentionScore": 0.830,
    "fitQualityZh": "推荐 3D 打印阻尼配合（0.20 mm）"
  },
  "parts": [
    {
      "id": "leg_y",
      "displayNameZh": "黑胡桃·角立柱",
      "species": "black_walnut",
      "stlFilename": "zongjiao_corner_leg_y.stl",
      "vertexCount": 144,
      "triangleCount": 284,
      "sizeMm": [36.00, 108.00, 36.00]
    },
    {
      "id": "rail_x",
      "displayNameZh": "花梨木·横枨",
      "species": "rosewood",
      "stlFilename": "zongjiao_corner_rail_x.stl",
      "vertexCount": 144,
      "triangleCount": 284,
      "sizeMm": [108.00, 36.00, 36.00]
    },
    {
      "id": "rail_z",
      "displayNameZh": "拉丝黄铜·主锁纵枨",
      "species": "brushed_brass",
      "stlFilename": "zongjiao_corner_rail_z.stl",
      "vertexCount": 144,
      "triangleCount": 284,
      "sizeMm": [36.00, 36.00, 108.00]
    }
  ],
  "disassemblySequence": [
    {"step": 1, "partId": "rail_z", "axis": "+Z"},
    {"step": 2, "partId": "rail_x", "axis": "+X"}
  ]
}
```

## 参数范围

| 字段 | 单位 | 有效范围 | 含义 |
| :--- | :--- | :--- | :--- |
| `beamWidthMm` | `mm` | `20.0 – 60.0` | 主方材截面边长 |
| `tenonLengthRatio` | 无量纲 | `0.45 – 1.15` | 榫长、搭接或悬挑比例 |
| `dovetailAngleDeg` | `deg` | `6.0 – 24.0` | 用户设定的燕尾斜壁倾角 |
| `effectiveDovetailAngleDeg` | `deg` | `≤ dovetailAngleDeg` | 满足卯壁剩余壁厚约束后的实际成形倾角（例如 36 mm / 1.15× / 0.20 mm 公差下请求 24° 时，实际成形约 20.6°） |
| `toleranceMm` | `mm` | `0.00 – 0.60` | 配合面单侧 3D 打印预留间隙 |

## 坐标系与网格约定

- 同包内所有 `.stl` 均使用毫米（`mm`）右手坐标系，装配体整体几何中心在原点 `(0, 0, 0)`。
- 导出分件由 `mortisecore` 直接生成，均为封闭 2-流形（Watertight 2-Manifold），外法线朝外、有向体积为正，不含退化三角面。
- 每次点击「打包导出 .ZIP」按毫秒时间戳独立归档，同一 `.zip` 内的 `.stl` 与 `.mortise.json` 来自同一份内存快照，不会互相覆盖或错配。
- `mechanicsEvaluation` 固定携带 `modelTag: "教学简化模型"`，仅作截面削弱与配合间隙的直观参考，不代替有限元计算或物理试件测试。
