---
name: "收纳与展示做法"
description: "书架墙、衣柜、橱柜、货架、酒桶架、展示柜、仓储工位的真实方块配方；收纳集中成带、交互面朝通道。"
---

# 收纳与展示做法

约定：局部坐标，`y=0` 是地面上方第一格，片段放进同一个 `[[part]]`。

## 原则
- **集中成一段“收纳带”**，不要每面墙平均摆几个箱子。同一用途的东西靠在一起：厨房的桶和烟熏炉一段、卧室的衣柜一段、书房的书架一面墙。
- 能打开的方块正面朝通道。箱子上方 1 格必须是空气或透明方块，否则打不开；木桶没有这个限制，所以木桶更适合叠放和嵌墙。
- 同一种木桶，放在工位旁是收纳，放在床边是床头柜。复用方块，换的是摆放的语境。

## 1) 书架墙（嵌墙 + 上下收边）
```toml
[[part]]
name = "storage_1"
priority = 0

[[part.action]]
type = "box"
block = "minecraft:bookshelf"
from = [0, 0, 0]
to = [4, 2, 0]

[[part.action]]
type = "line"
block = "minecraft:spruce_stairs[facing=north,half=top]"
from = [0, 3, 0]
to = [4, 3, 0]

[[part.action]]
type = "points"
block = "minecraft:stripped_spruce_log"
at = [[-1, 0, 0], [-1, 1, 0], [-1, 2, 0], [5, 0, 0], [5, 1, 0], [5, 2, 0]]
```
- 书架嵌进墙体（比墙面退进 1 格最好），两侧立去皮原木框，顶部倒置楼梯做檐口。这样读起来是“书柜”，而不是“一堆书架方块”。
- 1.20+ 可以混入 `chiseled_bookshelf[facing=south]`（空格），或 1.21.9+ 的 `*_shelf`，打破重复。
- 中间留一格放 `lectern[facing=south]` 或 `*_wall_sign`，表示阅读位或标签。

## 2) 衣柜（2 宽 × 2 高）
```toml
[[part]]
name = "storage_2"
priority = 0

[[part.action]]
type = "box"
block = "minecraft:spruce_planks"
from = [0, 0, 0]
to = [1, 1, 0]

[[part.action]]
type = "box"
block = "minecraft:spruce_trapdoor[facing=south,half=bottom,open=true]"
from = [0, 0, 1]
to = [1, 1, 1]
```
柜体是整块，前面一层打开的活板门做柜门（`facing=south` 贴北边缘，正好贴住柜体）。顶上可以放 `potted_*` 或一个装饰罐。

## 3) 橱柜 / 储物柜（桶 + 柜门）
```toml
[[part]]
name = "storage_3"
priority = 0

[[part.action]]
type = "line"
block = "minecraft:barrel[facing=south]"
from = [0, 0, 0]
to = [2, 0, 0]

[[part.action]]
type = "line"
block = "minecraft:spruce_slab[type=top]"
from = [0, 1, 0]
to = [2, 1, 0]
```
上方一层上半砖做台面，可以直接摆饰品。吊柜：离台面 1 格高的位置，挂一排 `*_trapdoor[half=top,open=false]` 或嵌墙的木桶。

## 4) 酒桶架 / 仓储货架
- 酒窖：木桶 `facing` 朝通道（`facing=south` 时桶口朝南），叠 2–3 层，层间不用隔板；两端立原木柱，顶部一根横梁（横放原木）。
- 货架：栅栏立柱 + 每层 `*_slab[type=top]` 搁板，搁板上放木桶、`decorated_pot`（1.20+）、`flower_pot`、蛋糕、南瓜灯等“货物”；货物下方是上半砖，贴合。
- 杂货铺柜台背后的货架墙比橱窗更能说明“这是店”。

## 5) 展示柜 / 标本台
- 玻璃罩：底座整块（如 `polished_deepslate`），上方 1–2 格用 `glass` 或 `tinted_glass`，罩内放 `amethyst_cluster`、`player_head`、`end_rod` 等单件展品；顶部一块抛光石或铜收口。
- 商铺柜台：顾客一侧用玻璃板挡住、两端用玻璃块或柱收边，店员一侧敞开（活板门做柜脸），从背后能补货；台面上摆这家店卖的东西（蛋糕放在整块上，不放在地毯上）。
- 店中间的陈列岛要低（1–2 格），站在门口能越过它看到后墙的货架和灯；不要和墙柜一样高。
- 招牌颜色集中在顾客第一眼会看的地方：从街上看就放在棚沿和门头，进店才看就放在入口旁一段墙面，不要把整个外壳都刷成主题色。
- 墙面展示：物品展示框需要实体墙面，写方块时不能放（实体不会写入），只能留出位置并告诉玩家手动挂。

## 6) 工位带（工坊、厨房、铁匠铺）
把功能方块连成一条靠墙的带子：`crafting_table`、`smithing_table`、`grindstone[face=floor]`、`stonecutter`、`loom`、`anvil`。上方一排 `*_trapdoor[half=top,open=false]` 或横放原木做工具挂板，挂 1–2 盏 `lantern[hanging=true]`。工位前留 2 格宽的操作通道。

## 检查
- 箱子上方是空气或透明方块；所有可交互方块的正面朝向通道。
- 收纳集中在一两段墙上，没有挡住门、窗和楼梯口。
