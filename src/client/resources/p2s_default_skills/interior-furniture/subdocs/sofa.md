---
name: "沙发与起居角做法"
description: "两人/三人沙发、L 形沙发、壁炉前起居角、窗边阅读角的真实方块配方。"
---

# 沙发与起居角做法

约定：局部坐标，`y=0` 是地面上方第一格，片段放进同一个 `[[part]]`。楼梯的 `facing` 指向靠背；打开的活板门贴在与 `facing` 相反的边缘。

## 1) 三人沙发（面朝南）
```toml
[[part]]
name = "sofa_1"
priority = 0

[[part.action]]
type = "line"
block = "minecraft:dark_oak_stairs[facing=north,half=bottom]"
from = [0, 0, 0]
to = [2, 0, 0]

# 扶手：两端打开的活板门
[[part.action]]
type = "points"
block = "minecraft:dark_oak_trapdoor[facing=west,half=bottom,open=true]"
at = [[-1, 0, 0]]

[[part.action]]
type = "points"
block = "minecraft:dark_oak_trapdoor[facing=east,half=bottom,open=true]"
at = [[3, 0, 0]]

# 加厚靠背：沙发后面一格（靠墙时可省略）
[[part.action]]
type = "line"
block = "minecraft:white_wool"
from = [0, 0, -1]
to = [2, 0, -1]
```
- 布艺色：深色木楼梯读成皮沙发；`birch_stairs`、`smooth_sandstone_stairs` 读成米色布沙发；`crimson_stairs`、`warped_stairs` 是红、青色布面。
- 沙发背后不靠墙时，用一排整块（羊毛、木板）做背板，比楼梯本身的靠背更厚实。

## 2) L 形沙发
主段 3 格面朝南（`facing=north`），转角格用 `*_stairs[facing=north,shape=outer_left]`（或 `outer_right`，视转角方向而定），侧段 2 格面朝东（`facing=west`）。`shape` 会随邻居自动重算，写入后看实景确认转角没有断开。

## 3) 壁炉前起居角（面朝北，壁炉在北墙）
```text
北墙:  [石框][营火][石框]
       空    空    空        ← 炉床前留 1 格
       [扶手椅]   [扶手椅]    ← 两把椅子斜对壁炉
            [茶几]
       [   三人沙发   ]      ← 背对房门
```
- 焦点只有一个：壁炉居中，沙发正对壁炉，两把椅子在两侧向内围合，茶几在中间（2×2 闭合上半活板门）。
- 炉床前 1 格不放可燃的家具和地毯；营火写在 `y=0` 的墙洞里，壁炉做法见 `lighting.md` 的壁炉条目，或预制件 `furniture/fireplace-hearth`。
- 座位离焦点 2–4 格。太远读不成“围坐”。

## 4) 窗边阅读角
```toml
[[part]]
name = "sofa_2"
priority = 0

# 窗下长凳（面朝南，背对窗所在的北墙）
[[part.action]]
type = "line"
block = "minecraft:spruce_stairs[facing=north,half=bottom]"
from = [0, 0, 0]
to = [1, 0, 0]

[[part.action]]
type = "points"
block = "minecraft:chiseled_bookshelf[facing=south]"
at = [[-1, 0, 0], [-1, 1, 0]]

[[part.action]]
type = "points"
block = "minecraft:lantern[hanging=false]"
at = [[2, 0, 0]]
```
窗台高 1 格，座位正好在窗下；一侧竖书架，另一侧一盏落地灯（灯笼放在整块或栅栏上）。`chiseled_bookshelf` 需要 1.20+，更早的版本用 `bookshelf`。

## 检查
- 座位朝向统一指向焦点（壁炉、电视墙、窗景）。
- 沙发前方至少 1 格可站立；整组家具和房门之间留出通道，不让人绕着沙发背进出。
