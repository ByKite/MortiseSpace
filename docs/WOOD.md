# V3 木材贴图

三套 Poly Haven [CC0](https://polyhaven.com/license) 素材原图保留在 scripts/wood。使用原始 1K JPG Diffuse、nor_gl 和 Rough，分别对应反照率、OpenGL 切线法线和粗糙度。由 Poly Haven 文件 API 获取并核对 MD5，运行时完全离线。

- black_walnut · [American Walnut Veneer](https://polyhaven.com/a/american_walnut_veneer)
- rosewood · [Rosewood Veneer 02](https://polyhaven.com/a/rosewood_veneer_02)
- maple · [White Maple Veneer](https://polyhaven.com/a/white_maple_veneer)

## 木坯取样

用 JDK 17 在仓库根目录执行 `java scripts/BakeWood.java`，可重建 `app/src/main/assets/wood` 的 9 张 PNG。烘焙器读取源材质，以参考角件的轴向、径向、偏心髓线和生长环位置决定取样位置。每个材种的侧面、端面和台阶共用一个木坯场，侧面按两列四行排布 8 个 768 × 288 切片，减轻斜视时各向同性缩小过滤造成的糊纹，端面有 5 个。每个切片有边缘留白以减小缩小时的串色。反照率为 1536²，法线和粗糙度为 768²。

导管沿弯曲的木轴延伸，孔隙会同时改变颜色、切线法线和粗糙度。枫木的孔隙较浅。预览按层解码，上传一张后释放对应位图，再读下一张。单张最大的 ARGB 位图为 9 MiB，不包含 SDK 纹理、压缩输入和驱动内存。

烘焙后重新读取 PNG，在两个端头与 8 个侧切方向取 4416 对交线样本，报告 RGB 逐通道平均绝对差。这项检查覆盖纹理源数据，不含灯光、GPU 过滤或头显显示。UV 保存在未移动的木件坐标内，取样规则见 `render/TimberSurface.kt`。

参考 [Cornell 实木结构建模](https://www.cs.cornell.edu/projects/wood/) 和 [EPFL Mokume](https://rgl.epfl.ch/publications/Larsson2025Mokume) 的多面一致性思路。这里只用解析模型结合照片做近似。参考木坯为默认案角，换料宽时按比例缩放。其他榫型的任意剖切与斜面使用邻近纹理切片，切面跨越取样层时可能出现变化。没有测量真实木坯内部的纤维。0.96 mm 圆角和遮蔽带只修饰案角显示，导出与碰撞保留原始几何。
