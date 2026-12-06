---
name: "照明与壁炉做法"
description: "吊灯、壁灯、落地灯、嵌入式灯、蜡烛组、壁炉的真实方块配方；光照等级与灯位规则。"
---

# 照明与壁炉做法

约定：局部坐标，`y=0` 是地面上方第一格，片段放进同一个 `[[part]]`。

## 光照规则
- 刷怪条件：1.18+ 方块光照为 0 才刷怪，更早版本 ≤ 7 就会刷。为了看起来明亮，室内地面仍以方块光照 ≥ 8 为目标；按一盏灯照亮半径约 6 格估算，房间每 5–7 格一盏。灯笼 15、火把 14、蜡烛 3/6/9/12（1–4 根）、营火 15、海晶灯 15、末地烛 14、铜灯随氧化变暗。
- 先放**功能光**（门口、工位、楼梯），再放**氛围光**（蜡烛、壁炉），最后补暗角。夜里截图检查，不要只看白天。
- 外墙灯笼多不代表室内够亮。每个封闭房间单独检查。

## 1) 吊灯（铁链 + 灯笼）
```toml
[[part]]
name = "lighting_1"
priority = 0

[[part.action]]
type = "line"
block = "minecraft:iron_chain[axis=y]"
from = [0, 2, 0]
to = [0, 3, 0]

[[part.action]]
type = "points"
block = "minecraft:lantern[hanging=true]"
at = [[0, 1, 0]]
```
- 1.21.9 之前的版本把 `iron_chain` 写成 `chain`；拿不准时先 `describe_block_state`。
- 铁链顶端要接天花整块；灯笼底离地 ≥ 2 格，别挡头。
- 枝形吊灯：中间一根链，下方十字摆 4 个 `lantern[hanging=true]` 挂在一圈 `*_fence` 或 `*_slab[type=bottom]` 下面。

## 2) 壁灯
- 最简单：`wall_torch[facing=south]`（贴北墙）或 `soul_wall_torch`。
- 托架壁灯：墙上伸出一块 `*_fence`，栅栏下面挂 `lantern[hanging=true]`。不要用闭合的上半活板门当托板，它的底面不完整，灯笼挂不住。
- 嵌墙灯：墙里埋一块 `shroomlight`、`glowstone` 或 `ochre_froglight`，前面盖一块打开的活板门做灯罩。

## 3) 落地灯
```toml
[[part]]
name = "lighting_2"
priority = 0

[[part.action]]
type = "line"
block = "minecraft:dark_oak_fence"
from = [0, 0, 0]
to = [0, 1, 0]

[[part.action]]
type = "points"
block = "minecraft:lantern[hanging=false]"
at = [[0, 2, 0]]
```
灯罩版：栅栏顶上放 `*_wool` 或 `white_stained_glass`，罩下方嵌一块 `glowstone`——但光源被罩住会变暗，更推荐直接用 `lantern` 或 `end_rod[facing=up]`。

## 4) 地灯 / 嵌入式顶灯
- 地灯：地板里埋一块 `sea_lantern` 或 `ochre_froglight`，上面盖 `*_carpet`（地毯不挡光，顶面平齐）；或者与地板齐平的 `*_copper_grate` 下面放光源。
- 现代顶灯：天花里嵌一排 `sea_lantern`/`pearlescent_froglight`，与天花齐平。

## 5) 蜡烛组
`candle[candles=1..4,lit=true]` 放在整块、上半砖、闭合上半活板门或栅栏顶上；不能放在下半砖上。同一台面放 1–2 组就够，单数更自然。

## 6) 壁炉（嵌墙，宽 3）
```toml
[[part]]
name = "lighting_3"
priority = 0

# 炉口：营火退进墙里 1 格（墙在 z=0，炉膛在 z=-1）
[[part.action]]
type = "points"
block = "minecraft:campfire[lit=true,facing=south]"
at = [[1, 0, -1]]

# 炉框：两侧与上沿用浅色石材，与深色墙面形成对比
[[part.action]]
type = "points"
block = "minecraft:stone_bricks"
at = [[0, 0, 0], [2, 0, 0], [0, 1, 0], [2, 1, 0]]

[[part.action]]
type = "line"
block = "minecraft:stone_brick_stairs[facing=north,half=top]"
from = [0, 2, 0]
to = [2, 2, 0]

# 炉床：向房间伸出 1 格、略高于地面的下半砖
[[part.action]]
type = "line"
block = "minecraft:stone_brick_slab[type=bottom]"
from = [0, 0, 1]
to = [2, 0, 1]
```
- 炉床比地面高半格，表示炉前石台；不要在它上面放地毯和饰品（下半砖顶面不完整）。
- 炉口暗、炉框亮，正面辨识度最高；斜看也有进深，不像营火贴墙。
- 炉膛上方是 1×1 烟道，一直通到屋顶外的烟囱（烟囱高出屋脊 ≥ 1 格）。
- 双火炉口：两个营火并排退进墙里，宽 4 的框。
- 炉前 1 格不放地毯和木家具。

## 检查
- 每个房间夜间地面光照 ≥ 8；楼梯和门口有灯。
- 悬挂灯具上方有支撑；落地的灯具下方是顶面完整的方块。
- 灯不在楼梯落脚点或门洞的 2 格净空内。
