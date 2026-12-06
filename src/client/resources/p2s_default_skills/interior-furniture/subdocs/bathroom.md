---
name: "卫浴做法"
description: "洗手台、浴缸、淋浴间、马桶、镜面与毛巾架的真实方块配方。"
---

# 卫浴做法

约定：局部坐标，`y=0` 是地面上方第一格，片段放进同一个 `[[part]]`。Minecraft 没有卫浴方块，靠**轮廓 + 材质 + 水**让人认出来：白色/浅色光滑材料、水、金属小件。

## 1) 洗手台 + 镜子（靠北墙）
```toml
[[part]]
name = "bathroom_1"
priority = 0

# 台面柜：石英整块，中间换水锅当水盆
[[part.action]]
type = "points"
block = "minecraft:smooth_quartz"
at = [[0, 0, 0], [2, 0, 0]]

[[part.action]]
type = "points"
block = "minecraft:water_cauldron[level=3]"
at = [[1, 0, 0]]

# 水龙头：水盆上方墙面的拉杆 / 铁按钮
[[part.action]]
type = "points"
block = "minecraft:lever[face=wall,facing=south,powered=false]"
at = [[1, 1, 0]]

# 镜子：墙面一块玻璃（与墙平齐），上方一盏小灯
[[part.action]]
type = "points"
block = "minecraft:light_gray_stained_glass"
at = [[1, 2, -1]]
```
- 拉杆贴在它北侧那格的墙上，`[1,1,0]` 的北面 `[1,1,-1]` 必须是实心墙。
- 柜门：前面一格放打开的 `*_trapdoor[facing=south,open=true]`（贴北边缘）。

## 2) 浴缸（2×1，嵌地或落地）
```toml
[[part]]
name = "bathroom_2"
priority = 0

[[part.action]]
type = "box"
block = "minecraft:smooth_quartz"
from = [0, 0, 0]
to = [3, 0, 2]

[[part.action]]
type = "line"
block = "minecraft:water[level=0]"
from = [1, 0, 1]
to = [2, 0, 1]
```
四周一圈石英边，中间 2 格水源；边沿想更薄，就把边换成 `smooth_quartz_slab[type=bottom]`，水的高度保持在格内。水源会流到相邻的空气格，边一定要封闭，写完看有没有外溢。`waterlogged` 的半砖也可以当浅水台。

## 3) 淋浴间
地面一格 `*_trapdoor[half=bottom,open=false]`（铁活板门像地漏格栅），上方 3 格处墙上一个 `tripwire_hook` 或 `lightning_rod[facing=down]` 当花洒；侧面两格高玻璃板（检查连接状态，见 `support-rules.md`）。

## 4) 马桶
```toml
[[part]]
name = "bathroom_3"
priority = 0

[[part.action]]
type = "points"
block = "minecraft:quartz_stairs[facing=north,half=bottom]"
at = [[0, 0, 0]]

[[part.action]]
type = "points"
block = "minecraft:quartz_slab[type=bottom]"
at = [[0, 0, -1]]
```
靠背是水箱（后面一格），座面是楼梯。也可以用 `hopper` + 上方活板门做更写实的版本。

## 5) 毛巾架与收纳
- 毛巾：墙上挂一面浅色或条纹 `*_wall_banner`（背后要有实心墙）。地毯不能贴墙，别拿地毯当毛巾。
- 小储物：木桶或 `decorated_pot` 放在浴缸端头。

## 组织
- 卫生间 3×4 足够：门开在短边，洗手台对门，浴缸或淋浴在最里面。
- 地面换成浅色材料（`calcite`、`white_concrete`、`smooth_quartz`、`diorite`），墙面下半部 1 格换瓷砖色，做出“墙裙”。
- 照明：天花一盏，镜子上方一盏；用 `end_rod` 或 `sea_lantern` 读成冷白光。

## 检查
- 水不外溢，所有水源都被方块围住。
- 墙面附着物（拉杆、旗帜、按钮）背后是实心墙。
