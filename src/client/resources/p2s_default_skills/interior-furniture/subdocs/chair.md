---
name: "椅子与座位做法"
description: "楼梯椅、扶手椅、长凳、高脚凳、王座、户外长椅的真实方块配方与朝向规则。"
---

# 椅子与座位做法

约定：局部坐标，`y=0` 是地面上方第一格。片段放进同一个 `[[part]]`。

## 朝向规则（最常出错）
- 楼梯的 `facing` 指向**高的靠背一侧**。坐的人面朝相反方向：人要面朝南坐，就用 `stairs[facing=north]`。
- 打开的活板门贴在**与 `facing` 相反的边缘**。椅子扶手放在椅子左右两格：左侧格 `facing=west`（贴东边缘），右侧格 `facing=east`（贴西边缘）。
- 墙牌 `*_wall_sign[facing=X]` 挂在它背后（与 X 相反方向）那格的侧面上；拿来做扶手时，背后要有方块可贴。

## 1) 基础楼梯椅（面朝南）
```toml
[[part]]
name = "chair_1"
priority = 0

[[part.action]]
type = "points"
block = "minecraft:oak_stairs[facing=north,half=bottom]"
at = [[0, 0, 0]]
```

## 2) 扶手椅（面朝南，活板门扶手）
```toml
[[part]]
name = "chair_2"
priority = 0

[[part.action]]
type = "points"
block = "minecraft:dark_oak_stairs[facing=north,half=bottom]"
at = [[1, 0, 0]]

[[part.action]]
type = "points"
block = "minecraft:dark_oak_trapdoor[facing=west,half=bottom,open=true]"
at = [[0, 0, 0]]

[[part.action]]
type = "points"
block = "minecraft:dark_oak_trapdoor[facing=east,half=bottom,open=true]"
at = [[2, 0, 0]]
```
- 高背扶手椅：不能在座位正上方 `[1,1,0]` 放方块（会挡住坐的人），改在椅子后方一格的上层 `[1,1,-1]` 放一块打开的活板门（`facing=north`，贴南边缘）或 `*_wall_sign[facing=south]`，做出高靠背轮廓。
- 软包效果：楼梯没有羊毛款，用颜色接近的楼梯（红色用 `crimson_stairs`，米白用 `birch_stairs` 或 `smooth_sandstone_stairs`）。

## 3) 长凳（3 格，面朝南）
```toml
[[part]]
name = "chair_3"
priority = 0

[[part.action]]
type = "line"
block = "minecraft:spruce_stairs[facing=north,half=bottom]"
from = [0, 0, 0]
to = [2, 0, 0]

[[part.action]]
type = "points"
block = "minecraft:spruce_trapdoor[facing=west,half=bottom,open=true]"
at = [[-1, 0, 0]]

[[part.action]]
type = "points"
block = "minecraft:spruce_trapdoor[facing=east,half=bottom,open=true]"
at = [[3, 0, 0]]
```
无靠背长凳：一排 `*_slab[type=bottom]`，两端同样用打开的活板门收口。

## 4) 高脚吧凳
```toml
[[part]]
name = "chair_4"
priority = 0

[[part.action]]
type = "points"
block = "minecraft:dark_oak_fence"
at = [[0, 0, 0]]

[[part.action]]
type = "points"
block = "minecraft:dark_oak_pressure_plate"
at = [[0, 1, 0]]
```
配 2 格高的吧台（见 `table.md` 第 5 条）。

## 5) 王座 / 主座（面朝南）
```toml
[[part]]
name = "chair_5"
priority = 0

[[part.action]]
type = "points"
block = "minecraft:polished_blackstone_stairs[facing=north,half=bottom]"
at = [[1, 1, 0]]

[[part.action]]
type = "points"
block = "minecraft:polished_blackstone_bricks"
at = [[1, 0, 0], [1, 1, -1], [1, 2, -1]]

[[part.action]]
type = "points"
block = "minecraft:polished_blackstone_wall"
at = [[0, 1, 0], [2, 1, 0]]

[[part.action]]
type = "points"
block = "minecraft:gold_block"
at = [[1, 3, -1]]

[[part.action]]
type = "points"
block = "minecraft:red_carpet"
at = [[1, 0, 1], [1, 0, 2]]
```
主座抬高一级（座下是整块台阶），背后两格高靠背，顶上一个点缀材料；前方地毯引出轴线。地毯下面是地板整块，不是半砖。

## 6) 户外长椅（公园）
```toml
[[part]]
name = "chair_6"
priority = 0

[[part.action]]
type = "line"
block = "minecraft:oak_stairs[facing=north,half=bottom]"
from = [0, 0, 0]
to = [2, 0, 0]

[[part.action]]
type = "points"
block = "minecraft:oak_fence"
at = [[-1, 0, 0], [3, 0, 0]]

[[part.action]]
type = "points"
block = "minecraft:lantern[hanging=false]"
at = [[-1, 1, 0]]
```

## 7) 卡座（餐厅，两排对坐）
两排楼梯椅面对面，中间一张 1 格宽的薄桌（闭合上半活板门或栅栏 + 压力板），座位背后靠墙或用 2 格高的 `*_planks` 隔断收住。卡座宽度 = 座位数，座位排不超过 3 个。

## 检查
- 所有座椅前方 1 格可站立，不正对墙。
- 扶手活板门真的贴在椅子一侧（用朝向规则核对）。
- 同一房间的椅子朝向统一指向桌子或视线焦点（壁炉、窗、舞台）。
