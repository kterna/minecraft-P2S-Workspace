---
name: "桌子做法"
description: "边几、餐桌、书桌、窗下薄桌、吧台、工作台的真实方块配方；含桌面与饰品的贴合规则。"
---

# 桌子做法

约定：局部坐标，正面朝南（+Z），`y=0` 是成品地面上方第一格。座椅高度是楼梯座面（0.5），所以**桌面高度 1.0–1.5 都能读成桌子**。饰品摆放先看 `subdocs/support-rules.md`。

## 选型

| 用途 | 推荐做法 | 桌面高度 | 能直接摆饰品 |
|---|---|---|---|
| 边几、床头小桌 | 栅栏 + 压力板 | 1.06 | 压力板上不再放东西 |
| 靠墙书桌、窗下桌 | 闭合上半活板门连排（下方留空或放桶） | 1.0 | ✔ 花盆、蜡烛、讲台 |
| 餐桌、长桌 | 栅栏/石墙腿 + 下半砖桌面 | 1.5 | 下半砖上 ✘，饰品放在中央整块或上半砖上 |
| 厚重木桌、工作台 | 整块（桶、木板、去皮原木横放） | 1.0 | ✔ |
| 吧台、柜台 | 整块柜体 + 上半砖台面 | 2.0 | ✔ |

## 1) 栅栏边几（1×1）
```toml
[[part]]
name = "table_1"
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
变体：栅栏换成 `*_wall`（石质）；压力板换成 `potted_*`（花几）或 `lantern`（灯几）。

## 2) 窗下薄桌（3×1，靠北墙）
闭合的上半活板门连排成薄板，下方留空，显得轻巧。末端放讲台表示翻开的书，桌面只放一簇蜡烛加一盆花，另一端留白。
```toml
[[part]]
name = "table_2"
priority = 0

[[part.action]]
type = "line"
block = "minecraft:spruce_trapdoor[facing=south,half=top,open=false]"
from = [0, 0, 0]
to = [2, 0, 0]

[[part.action]]
type = "points"
block = "minecraft:candle[candles=3,lit=true]"
at = [[0, 1, 0]]

[[part.action]]
type = "points"
block = "minecraft:potted_azalea_bush"
at = [[1, 1, 0]]

[[part.action]]
type = "points"
block = "minecraft:lectern[facing=south]"
at = [[3, 0, 0]]
```
单格变体：一块闭合上半活板门托一个花盆，紧挨床或书架，代替另堆一个床头柜。

## 3) 四人餐桌（2×3，腿 + 下半砖）
```toml
[[part]]
name = "table_3"
priority = 0

[[part.action]]
type = "points"
block = "minecraft:spruce_fence"
at = [[0, 0, 0], [1, 0, 0], [0, 0, 2], [1, 0, 2]]

[[part.action]]
type = "box"
block = "minecraft:spruce_slab[type=bottom]"
from = [0, 1, 0]
to = [1, 1, 2]

# 椅子：楼梯靠背朝外，座面朝桌
[[part.action]]
type = "points"
block = "minecraft:spruce_stairs[facing=west,half=bottom]"
at = [[-1, 0, 1]]

[[part.action]]
type = "points"
block = "minecraft:spruce_stairs[facing=east,half=bottom]"
at = [[2, 0, 1]]
```
- 桌面别改成上半砖。中间摆花或烛台时，可以把中央一格换成 `spruce_planks`（顶面 1.0，比桌面高半格，像桌上的托盘或木箱），再在它上面放东西。
- 长桌：中段不要每格都放腿，每隔 2–3 格放一根即可，读起来更像桌子。

## 4) 厚重木桌 / 工作台（3×1，靠墙）
```toml
[[part]]
name = "table_4"
priority = 0

[[part.action]]
type = "line"
block = "minecraft:stripped_spruce_log[axis=x]"
from = [0, 0, 0]
to = [2, 0, 0]

[[part.action]]
type = "points"
block = "minecraft:smithing_table"
at = [[3, 0, 0]]

[[part.action]]
type = "points"
block = "minecraft:lantern[hanging=false]"
at = [[0, 1, 0]]
```
横放去皮原木做桌面，比木板的纹理更像木桌。工作台类建议把功能方块（工作台、切石机、砂轮、织布机）连成一条“工位带”，不要分散在各面墙。

## 5) 吧台 / 柜台（长 n，前挡板）
```toml
[[part]]
name = "table_5"
priority = 0

[[part.action]]
type = "line"
block = "minecraft:barrel[facing=north]"
from = [0, 0, 0]
to = [4, 0, 0]

[[part.action]]
type = "line"
block = "minecraft:dark_oak_slab[type=top]"
from = [0, 1, 0]
to = [4, 1, 0]

[[part.action]]
type = "line"
block = "minecraft:dark_oak_trapdoor[facing=south,half=bottom,open=true]"
from = [0, 0, 1]
to = [4, 0, 1]
```
- 前挡板用打开的活板门（占南侧格的北边缘），给柜体加一层进深。
- 吧台椅用 `*_fence` + 上方压力板，或者 `*_stairs` 朝向柜台。

## 6) 茶几 / 矮桌（2×2）
```toml
[[part]]
name = "table_6"
priority = 0

[[part.action]]
type = "box"
block = "minecraft:spruce_trapdoor[facing=south,half=top,open=false]"
from = [0, 0, 0]
to = [1, 0, 1]
```
四块闭合上半活板门拼成一张低矮桌面，配沙发（见 `sofa.md`）。桌上可放一个 `potted_*` 或 `candle`。

## 检查
- 桌面材料和桌腿顶部真实接触（下半砖坐在腿上，上半活板门挂在格顶）。
- 饰品下面是整块、上半砖或闭合上半活板门。
- 桌边至少一侧留 1 格通道；椅子前方不堵。
