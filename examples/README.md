# 示例蓝图库（`examples/blueprints/`）

本目录提供 4 份通过 `MortiseBlueprintImporter` 严格 schema 校验的 `.mortise.json` 蓝图，覆盖明式家具角柱、FDM 可打印燕尾匣、宋式微缩斗拱与六柱鲁班锁。

## 使用方法

1. 打开任意 `.mortise.json` 文件并复制全文到剪贴板；
2. 在 `MortiseSpace` 右窗底部点击 **「剪贴板导入」**，即可瞬间重构对应木构、刷新力学评估并重置拆装挑战；
3. 也可以直接点击右窗内置的 4 枚快捷预设按钮一键载入。

## 目录清单

| 文件 | 木构类型 | 参数摘要 | 教学与制造用途 |
| --- | --- | --- | --- |
| [zongjiao_ming_tight.mortise.json](blueprints/zongjiao_ming_tight.mortise.json) | `zongjiao_corner` | 42 mm · 0.90× · 0.05 mm | 演示明式方桌三向暗榫紧配互锁 |
| [dovetail_fdm_020.mortise.json](blueprints/dovetail_fdm_020.mortise.json) | `dovetail` | 36 mm · 0.88× · 15.0° · 0.20 mm | 满足「工单②：高锁止厚壁燕尾」与 FDM 打印试配 |
| [song_dougong_mini.mortise.json](blueprints/song_dougong_mini.mortise.json) | `song_dougong` | 24 mm · 0.90× · 0.20 mm | 宋式微缩斗拱正置散斗逐层拆装演示 |
| [luban_lock_6_exam.mortise.json](blueprints/luban_lock_6_exam.mortise.json) | `luban_lock_6` | 36 mm · 0.90× · 0.20 mm | 素木盲考与逆向重装“一步之后死锁预警”经典教案 |
