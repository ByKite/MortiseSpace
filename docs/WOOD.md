# V3 木材贴图

三套 Poly Haven [CC0](https://polyhaven.com/license) 素材存放在 app/src/main/assets/wood。使用原始 1K JPG Diffuse、nor_gl 和 Rough，分别对应反照率、OpenGL 切线法线和粗糙度。由 Poly Haven 文件 API 获取并核对 MD5，运行时完全离线。

- black_walnut · [American Walnut Veneer](https://polyhaven.com/a/american_walnut_veneer)
- rosewood · [Rosewood Veneer 02](https://polyhaven.com/a/rosewood_veneer_02)
- maple · [White Maple Veneer](https://polyhaven.com/a/white_maple_veneer)

显示时按木料局部坐标取样并调色。反照率图集为 1024²，法线和粗糙度图集为 512²。高 V 区为端面，按 PICO 位图坐标放在图集上方。端面以程序化偏心年轮近似，未复原真实木坯的体积纤维。外缘修饰仅用于展示，导出和碰撞仍用原始几何。
