---
name: "厨房做法"
description: "中世纪灶台、现代整体厨房、中岛、吊柜、水槽、餐边柜的真实方块配方；工作三角与工位带规则。"
---

# 厨房做法

约定：局部坐标，`y=0` 是地面上方第一格，片段放进同一个 `[[part]]`。

## 组织
- 厨房 = 一条靠墙的工位带：**储物（桶）→ 备料台 → 水槽 → 灶（烟熏炉/营火）**，按做饭顺序排，总长 4–7 格。不要把灶、水、柜分散在三面墙上。
- 台面统一高度：整块柜体（桶、木板、`smoker`）高 1 格，台面就在格顶，上面能放饰品。
- 工位带前留 2 格宽通道；中岛与工位带之间也是 2 格。
- 灶上方 2 格内不放可燃物；营火灶上方留 1 格空，再接一个竖向烟道通到屋顶。

## 1) 中世纪灶台（靠北墙，长 5）
```toml
[[part]]
name = "kitchen_1"
priority = 0

# 柜体与设备：桶 - 桶 - 水锅 - 烟熏炉 - 桶
[[part.action]]
type = "points"
block = "minecraft:barrel[facing=up]"
at = [[0, 0, 0], [1, 0, 0], [4, 0, 0]]

[[part.action]]
type = "points"
block = "minecraft:water_cauldron[level=3]"
at = [[2, 0, 0]]

[[part.action]]
type = "points"
block = "minecraft:smoker[facing=south,lit=true]"
at = [[3, 0, 0]]

# 台面上的饰品（下方是整块桶，贴合）
[[part.action]]
type = "points"
block = "minecraft:decorated_pot"
at = [[0, 1, 0]]

[[part.action]]
type = "points"
block = "minecraft:candle[candles=2,lit=true]"
at = [[4, 1, 0]]

# 吊柜：上方一排闭合上半活板门（离台面空 1 格）
[[part.action]]
type = "line"
block = "minecraft:spruce_trapdoor[facing=south,half=top,open=false]"
from = [0, 2, 0]
to = [4, 2, 0]

# 灯：吊柜下沿的上半活板门底面不完整，灯笼挂不住；台面上放一盏
[[part.action]]
type = "points"
block = "minecraft:lantern[hanging=false]"
at = [[1, 1, 0]]
```
- 要做吊灯，就挂在天花上：灯笼上方是整块、下半砖、栅栏或铁链（1.21.9+ `iron_chain`，更早 `chain`）。
- `decorated_pot`、`candle` 是 1.20+/1.17+ 方块；更早版本用 `flower_pot`、`torch`。

## 2) 营火炉灶（壁炉式，嵌墙）
营火退进墙内 1 格，两侧和上沿用石砖或砖块收框，上沿用 `*_stairs[half=top]` 做出挑的炉罩，炉罩上方是向上的烟道（整块围成 1×1 竖井，开口到屋顶）。

## 3) 现代整体厨房（靠北墙）
```toml
[[part]]
name = "kitchen_2"
priority = 0

[[part.action]]
type = "line"
block = "minecraft:white_concrete"
from = [0, 0, 0]
to = [4, 0, 0]

# 柜门：前面一格的打开铁活板门（贴北边缘）
[[part.action]]
type = "line"
block = "minecraft:iron_trapdoor[facing=south,half=bottom,open=true]"
from = [0, 0, 1]
to = [4, 0, 1]

# 水槽：柜体中段换成水锅
[[part.action]]
type = "points"
block = "minecraft:water_cauldron[level=3]"
at = [[2, 0, 0]]

# 灶：黑石压力板放在柜体上方，表示电磁炉
[[part.action]]
type = "points"
block = "minecraft:polished_blackstone_pressure_plate"
at = [[4, 1, 0]]

# 吊柜：离台面 1 格空，再一排上半砖
[[part.action]]
type = "line"
block = "minecraft:smooth_quartz_slab[type=top]"
from = [0, 2, 0]
to = [4, 2, 0]
```
- 现代风格的“台面”就是柜体整块的顶面；想让台面和柜体有色差，柜体用 `white_concrete`，台面行改成在柜体上方放 `*_pressure_plate` 或地毯（顶面完整，贴合）。
- 冰箱：2 格高 `iron_block` 或 `white_concrete`，前面一扇 `iron_door`，或两块打开的铁活板门。

## 4) 中岛（2×3，带吧凳）
柜体整块 2×3，台面就是顶面；一侧 1 格外放 `*_fence` + 压力板吧凳，或楼梯朝向中岛。中岛四周都留 2 格通道。

## 5) 餐边柜 / 碗柜（墙龛）
在墙上挖一个 3 宽 × 2 高、1 格深的龛：下层木桶（台面），上层 `*_slab[type=top]` 搁板，搁板上放 `flower_pot`、`decorated_pot`、蛋糕。龛口上沿用倒置楼梯收边。

## 检查
- 工位带连续，顺序合理，前方 2 格通道。
- 吊灯上方有支撑；营火上方有烟道。
- 台面饰品下面都是整块或上半砖。
