---
name: "户外与庭院做法"
description: "野餐桌、躺椅、秋千、凉亭、藤架、花箱、四向落水喷泉、烤架、井的真实方块配方。"
---

# 户外与庭院做法

约定：局部坐标，`y=0` 是地面上方第一格，片段放进同一个 `[[part]]`。户外件比室内大一号、少一些小饰品，远看靠轮廓认出来。

## 1) 野餐桌（带两侧长凳）
```toml
[[part]]
name = "outdoor_1"
priority = 0

[[part.action]]
type = "points"
block = "minecraft:oak_fence"
at = [[0, 0, 1], [2, 0, 1]]

[[part.action]]
type = "line"
block = "minecraft:oak_slab[type=bottom]"
from = [0, 1, 1]
to = [2, 1, 1]

[[part.action]]
type = "line"
block = "minecraft:oak_stairs[facing=north,half=bottom]"
from = [0, 0, 0]
to = [2, 0, 0]

[[part.action]]
type = "line"
block = "minecraft:oak_stairs[facing=south,half=bottom]"
from = [0, 0, 2]
to = [2, 0, 2]
```
长凳的楼梯靠背朝外、座面朝桌：北侧凳 `facing=north`，南侧凳 `facing=south`。

## 2) 躺椅（带软垫）
```toml
[[part]]
name = "outdoor_2"
priority = 0

# 靠背抬起端
[[part.action]]
type = "points"
block = "minecraft:birch_stairs[facing=north,half=bottom]"
at = [[0, 0, 0]]

# 躺面：上半砖托地毯（下半砖上铺地毯会留缝）
[[part.action]]
type = "line"
block = "minecraft:birch_slab[type=top]"
from = [0, 0, 1]
to = [0, 0, 2]

[[part.action]]
type = "line"
block = "minecraft:white_carpet"
from = [0, 1, 1]
to = [0, 1, 2]
```
要更低矮的躺面：用 `birch_slab[type=bottom]`，不铺地毯，改用整块羊毛表示软垫。

## 3) 双人秋千
两根 3 格高原木立柱，间距 3 格，顶上一根横放原木；横梁下各垂一根 `iron_chain`（1.21.9 前写 `chain`）到离地 1 格，链下一排 2 格的楼梯座（朝向开放一侧）。座椅本身靠链挂着，下方留空。

## 4) 凉亭（3×3，四角柱）
```toml
[[part]]
name = "outdoor_3"
priority = 0

[[part.action]]
type = "points"
block = "minecraft:stripped_dark_oak_log"
at = [[0, 0, 0], [2, 0, 0], [0, 0, 2], [2, 0, 2], [0, 1, 0], [2, 1, 0], [0, 1, 2], [2, 1, 2], [0, 2, 0], [2, 2, 0], [0, 2, 2], [2, 2, 2]]

# 屋面：外挑 1 格的下半砖顶，中心加一块整块做宝顶
[[part.action]]
type = "box"
block = "minecraft:dark_oak_slab[type=bottom]"
from = [-1, 3, -1]
to = [3, 3, 3]

[[part.action]]
type = "points"
block = "minecraft:dark_oak_planks"
at = [[1, 4, 1]]

[[part.action]]
type = "points"
block = "minecraft:lantern[hanging=true]"
at = [[1, 2, 1]]
```
- 屋顶外挑 1 格，柱间留 2 格高通行净空；中心挂一盏灯（上方是半砖，底面完整）。
- 柱头可以加 `*_stairs[half=top]` 做雀替/托架，朝外。

## 5) 藤架 / 葡萄架
栅栏立柱，每隔 3 格一根，柱顶一层间隔排列的 `*_slab[type=bottom]` 或打开的活板门（格栅感），在格栅边缘挂 `vine`，地面种 `*_azalea`、`rose_bush`。

## 6) 窗下花箱
墙外一排闭合的上半活板门做托板（见 `support-rules.md` 第 4 条），托板上排一列 `potted_*`。想做成有土的花槽：托板位置改成一排 `dirt` 或 `rooted_dirt`，外侧贴一排打开的活板门挡土，土上种 `azalea`、花或 `sweet_berry_bush`。

## 7) 四向落水喷泉（7×7）
```text
俯视（y=0 池沿）:
  S S S S S S S        S = stone_brick_stairs，朝内收边
  S . . . . . S        . = 池底下方是整块，水在 y=0
  S . . P . . S        P = 中央石砖柱（y=0..2）
  S . P P P . S        柱顶 y=3 放一格水源，向四个正方向落下
  S . . P . . S
  S . . . . . S
  S S S S S S S
```
- 池底和池沿必须封闭；只放源头一格水，让它自然流下；写完后看水有没有流出池外。
- 雕纹石砖只点在轴线和柱顶，灯笼压在外圈池缘附近，不抢水柱的轮廓。
- 小型版：3×3 池 + 中央一个 `*_wall` 柱，柱顶一个 `lantern` 或 `decorated_pot`，不用水。

## 8) 烤架 / 户外灶
`campfire[lit=true]` 嵌在一圈 `bricks` 或 `polished_blackstone` 矮墙里，营火上方放 `*_trapdoor[half=bottom,open=false]`（铁格），旁边一张工作台面（木桶 + 上半砖）。营火周围 1 格不放木家具。

## 9) 水井
3×3 石砖矮墙围住中间一格深水，四角立栅栏，顶上是小坡屋顶（楼梯）。屋顶下横梁中间可以挂一段 `iron_chain`（1.21.9 前写 `chain`），水桶不能作为方块摆放，链下留空或挂一盏 `lantern[hanging=true]`。

## 检查
- 户外家具周围留 1–2 格通道；入口路线不被喷泉、凉亭挡住。
- 水体封闭不外溢；营火、灯笼远离树叶和木结构 1 格。
- 坐具朝向一致：朝景（水、花园、远景）或朝桌。
