---
name: "床与卧室做法"
description: "单人床、双人床、窗下床组、床龛、带床头柜/床幔的卧室配方，以及床的朝向与通道规则。"
---

# 床与卧室做法

约定：局部坐标，`y=0` 是地面上方第一格，片段放进同一个 `[[part]]`。

## 床的状态
- 一张床 = 两格：`part=head`（枕头端）和 `part=foot`。`facing` 指向**床头方向**：`facing=north` 时床头在北，`head` 在 z 较小的一格。
- 例：床头靠北墙 → `head` 在 `[0,0,0]`，`foot` 在 `[0,0,1]`，两格都写 `facing=north`。
- 双人床 = 两张同色床并排（同 `facing`）。

## 1) 单人床 + 床头小台（床头靠北墙）
```toml
[[part]]
name = "bed_1"
priority = 0

[[part.action]]
type = "points"
block = "minecraft:white_bed[facing=north,part=head]"
at = [[0, 0, 0]]

[[part.action]]
type = "points"
block = "minecraft:white_bed[facing=north,part=foot]"
at = [[0, 0, 1]]

# 床头小台：一块闭合上半活板门托花盆，或木桶托蜡烛
[[part.action]]
type = "points"
block = "minecraft:spruce_trapdoor[facing=south,half=top,open=false]"
at = [[1, 0, 0]]

[[part.action]]
type = "points"
block = "minecraft:potted_lily_of_the_valley"
at = [[1, 1, 0]]
```

## 2) 双人床 + 两侧床头柜 + 床尾凳
```toml
[[part]]
name = "bed_2"
priority = 0

[[part.action]]
type = "points"
block = "minecraft:red_bed[facing=north,part=head]"
at = [[1, 0, 0], [2, 0, 0]]

[[part.action]]
type = "points"
block = "minecraft:red_bed[facing=north,part=foot]"
at = [[1, 0, 1], [2, 0, 1]]

[[part.action]]
type = "points"
block = "minecraft:barrel[facing=up]"
at = [[0, 0, 0], [3, 0, 0]]

[[part.action]]
type = "points"
block = "minecraft:candle[candles=2,lit=true]"
at = [[0, 1, 0]]

[[part.action]]
type = "points"
block = "minecraft:lantern[hanging=false]"
at = [[3, 1, 0]]

# 床尾凳：楼梯靠背贴床尾
[[part.action]]
type = "line"
block = "minecraft:spruce_stairs[facing=north,half=bottom]"
from = [1, 0, 2]
to = [2, 0, 2]
```
- 床头板：把床头后面那段墙（`z=-1`，`y=0..1`）换成与墙面不同的材料，比如横放的去皮原木或 `*_planks`，在墙里嵌出一块床头板；不要在床格里另放方块。
- 床幔、四柱床：四角立栅栏，顶上一圈 `*_slab[type=bottom]` 或打开的活板门，侧面挂羊毛或旗帜。床周围要留出 1 格能走到床侧。

## 3) 窗下组合床（三床并排，宿舍/客房）
三张床并排靠窗墙，床头朝窗；床尾一排空白 `*_wall_sign` 或打开的活板门做连续木饰边；两端各一个木桶，一边放蜡烛，一边放盆栽。
- 窗宽覆盖床组的宽度，玻璃起在床头上方（窗台高 ≥ 1 格），这样床和窗看起来是一起设计的。
- 床尾至少留 1 格通道；能缩成双床，但保留床脚通道。

## 4) 床龛 / 阁楼床
床放进一个 2–3 格宽、比房间低 1 格的凹龛：龛口用倒置楼梯或上半砖做低矮门楣，龛内一盏 `lantern[hanging=true]`。阁楼坡屋顶下的床，床头朝低矮的一侧，床脚朝高的一侧（人起身的位置要够高）。

## 卧室组织
- 床的位置：床头靠实墙，不靠门所在的墙；从门口看过去，床侧面或床尾先进入视线。
- 收纳（衣柜、箱子）集中在门旁或床对面一段墙；梳妆台、书桌放在窗下采光。
- 卧室层净高 3 格就够；比起居层低 1 格更有亲切感。
- 夜间光源：床头一盏灯或蜡烛就够，天花再挂一盏，避免整片亮灯。

## 检查
- 每张床的 `head`、`foot` 都在房内，朝向一致，床侧至少一面可走到。
- 床头小台上的饰品下方是整块、上半砖或闭合上半活板门。
- 旋转或镜像床组后，检查 `facing` 与头尾的相对位置。
