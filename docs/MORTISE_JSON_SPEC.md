# `.mortise.json` 参数蓝图格式说明（`mortise.v1`）

`MortiseSpace · 榫卯工坊` 导出的每个 `.zip` 造物包里，除了各构件的毫米级 `.stl` 文件，还会附带一份同快照生成的 `.mortise.json`。它记录这组榫卯的参数、分件清单、合法拆解顺序和教学简化截面估算，同时支持通过应用右侧「导入蓝图」重新读入，一键复原对应的榫型与参数。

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

## 参数范围与双向导入校验（`MortiseBlueprintImporter`）

右侧参数窗内置剪贴板导入与四组经典预设，统一走 `MortiseBlueprintImporter.importJson()` 严格校验。遇到空文本、畸形 JSON、字段缺失或参数越界时直接返回错误码并保留当前场景，不会崩溃：

| 字段 | 单位 | 有效范围 | 校验规则 |
| :--- | :--- | :--- | :--- |
| `schema` | — | `"mortise.v1"` | 必填字符串，其他版本返回 `UNSUPPORTED_SCHEMA` |
| `units` | — | `"mm"` | 若填写须为 `"mm"`，否则返回 `INVALID_UNITS` |
| `jointType` | — | 7 款内置木构 `id` | 必填字符串，未知类型返回 `UNKNOWN_JOINT_TYPE` |
| `beamWidthMm` | `mm` | `20.0 – 60.0` | 主方材截面边长，须为有限 JSON 数值 |
| `tenonLengthRatio` | 无量纲 | `0.45 – 1.15` | 榫长、搭接或悬挑比例，须为有限 JSON 数值 |
| `dovetailAngleDeg` | `deg` | `6.0 – 24.0` | 设定的燕尾斜壁倾角，须为有限 JSON 数值 |
| `effectiveDovetailAngleDeg` | `deg` | `≤ dovetailAngleDeg` | 导出只读参考值，记录卯壁剩余壁厚限幅后的实际成形角（如 `36 mm / 1.15× / 0.20 mm` 请求 `24°` 时实成约 `20.6°`） |
| `toleranceMm` | `mm` | `0.00 – 0.60` | 配合面单侧 3D 打印预留间隙，须为有限 JSON 数值 |

- **体积与结构防御**：单份输入上限 `256 KiB`（`262,144` 字节，超限返回 `PAYLOAD_TOO_LARGE`）；使用严格 JSON 语法预检（拒绝注释、尾随多余字符、重复键、超 64 层嵌套及字符串/布尔充当数值），端点允许 `1e-3` 浮点舍入余量。
- **内置经典预设**：应用内置四组 `mortise.v1` 预设蓝图（明式紧配粽角榫、FDM 打印半暗燕尾匣、宋式微缩斗拱、教学六柱鲁班锁），点选后与剪贴板走同一解析通道。

## 坐标系与网格约定

- 同包内所有 `.stl` 均使用毫米（`mm`）右手坐标系，装配体整体几何中心在原点 `(0, 0, 0)`。
- 导出分件由 `mortisecore` 直接生成，均为封闭 2-流形（Watertight 2-Manifold），外法线朝外、有向体积为正，不含退化三角面。全参数域 378 组笛卡尔积扫描测试已验证上述几何不变量与 BFS 拆解可解性。
- 每次点击「打包导出 .ZIP」按毫秒时间戳独立归档，同一 `.zip` 内的 `.stl` 与 `.mortise.json` 来自同一份内存快照，不会互相覆盖或错配。
- `mechanicsEvaluation` 固定携带 `modelTag: "教学简化模型"`，仅作截面削弱与配合间隙的直观参考，不代替有限元计算或物理试件测试。
