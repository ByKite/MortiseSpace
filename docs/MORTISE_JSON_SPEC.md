# `.mortise.json` 开放参数蓝图规范（`mortise.v1`）

`MortiseSpace · 榫卯工坊` 导出的 `.mortise.json` 文件用于完整描述一款参数化传统木构的尺寸、配合公差、拆解锁序与教学简化截面评估，便于二次开发、教学课件复用或外部 CAD/切片工具联动。

## 字段定义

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
      "vertexCount": 240,
      "triangleCount": 120,
      "sizeMm": [36.00, 108.00, 36.00]
    }
  ],
  "disassemblySequence": [
    {"step": 1, "partId": "rail_z", "axis": "+Z"},
    {"step": 2, "partId": "rail_x", "axis": "+X"}
  ]
}
```

## 参数边界约束

| 字段 | 单位 | 合法区间 | 说明 |
| :--- | :--- | :--- | :--- |
| `beamWidthMm` | `mm` | `20.0 – 60.0` | 主方材截面宽度/厚度 |
| `tenonLengthRatio` | 无量纲 | `0.45 – 1.15` | 榫长、搭接或挑出臂长比例 |
| `dovetailAngleDeg` | `deg` | `6.0 – 24.0` | 燕尾榫斜壁倾角或暗榫步阶微调 |
| `toleranceMm` | `mm` | `0.00 – 0.60` | 配合面 3D 打印单侧/界面预留公差 |

## 坐标与流形约定

- 所有伴生 `.stl` 文件均采用 **毫米（mm）** 右手坐标系，整体装配体几何中心归零。
- `mortisecore` 保证所有导出分件为**封闭 2-流形（Watertight 2-Manifold）**、外法线一致、有向体积为正且零退化三角面。
- `mechanicsEvaluation` 字段恒带 `modelTag: "教学简化模型"`，仅用于木构教学与直觉对比，不构成工程有限元认证。
