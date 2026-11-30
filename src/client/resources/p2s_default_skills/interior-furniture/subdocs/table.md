---
name: "桌子模板"
description: "餐桌、书桌、茶几、工作台等多风格模板（10+示例）。"
---

# 桌子模板
以下示例采用标准工作区 `[[part]]` / `[[part.action]]` 片段，可用于 `workspace/*.toml`（`write`）、`set_part` 或 `script`（`ws.load` / `ws.save` / `geo.*`）。


## 使用约定
- 所有模板为局部坐标，可直接整体平移复用。
- 台面优先 `plane(axis=y)`，桌腿优先 `points` 或 `line`。

## 1) 玻璃茶几
```toml
[[part]]
name = "table_1"
priority = 0

[[part.action]]
type = "plane"
block = "glass_top"
axis = "y"
mode = "solid"
from = [0, 1, 0]
to = [2, 1, 2]

[[part.action]]
type = "points"
block = "metal_leg"
at = [[0, 0, 0], [2, 0, 0], [0, 0, 2], [2, 0, 2]]
```

## 2) 办公桌（带抽屉）
```toml
[[part]]
name = "table_2"
priority = 0

[[part.action]]
type = "plane"
block = "desk_top"
axis = "y"
mode = "solid"
from = [0, 1, 0]
to = [4, 1, 2]

[[part.action]]
type = "box"
block = "desk_side"
mode = "solid"
from = [0, 0, 0]
to = [0, 0, 2]

[[part.action]]
type = "box"
block = "desk_side"
mode = "solid"
from = [4, 0, 0]
to = [4, 0, 2]

[[part.action]]
type = "box"
block = "drawer"
mode = "solid"
from = [1, 0, 0]
to = [2, 0, 1]
```

## 3) 极简餐桌（6人）
```toml
[[part]]
name = "table_3"
priority = 0

[[part.action]]
type = "plane"
block = "table_top"
axis = "y"
mode = "solid"
from = [0, 1, 0]
to = [5, 1, 2]

[[part.action]]
type = "line"
block = "table_support"
from = [2, 0, 1]
to = [3, 0, 1]
```

## 4) 橡木餐桌
```toml
[[part]]
name = "table_4"
priority = 0

[[part.action]]
type = "plane"
block = "oak_top"
axis = "y"
mode = "solid"
from = [0, 1, 0]
to = [4, 1, 2]

[[part.action]]
type = "points"
block = "oak_leg"
at = [[0, 0, 0], [4, 0, 0], [0, 0, 2], [4, 0, 2]]
```

## 5) 酒馆大桌
```toml
[[part]]
name = "table_5"
priority = 0

[[part.action]]
type = "box"
block = "tavern_top"
mode = "solid"
from = [0, 1, 0]
to = [6, 1, 2]

[[part.action]]
type = "line"
block = "tavern_leg"
from = [0, 0, 1]
to = [0, 0, 1]

[[part.action]]
type = "line"
block = "tavern_leg"
from = [6, 0, 1]
to = [6, 0, 1]

[[part.action]]
type = "points"
block = "table_decor"
at = [[2, 2, 1], [4, 2, 1]]
```

## 6) 工匠工作台
```toml
[[part]]
name = "table_6"
priority = 0

[[part.action]]
type = "box"
block = "work_top"
mode = "solid"
from = [0, 1, 0]
to = [3, 1, 2]

[[part.action]]
type = "box"
block = "tool_box"
mode = "solid"
from = [0, 0, 0]
to = [0, 0, 1]

[[part.action]]
type = "box"
block = "tool_box"
mode = "solid"
from = [3, 0, 0]
to = [3, 0, 1]

[[part.action]]
type = "points"
block = "tool_item"
at = [[1, 2, 1], [2, 2, 1]]
```

## 7) 日式矮桌
```toml
[[part]]
name = "table_7"
priority = 0

[[part.action]]
type = "plane"
block = "low_top"
axis = "y"
mode = "solid"
from = [0, 0, 0]
to = [3, 0, 2]

[[part.action]]
type = "points"
block = "zabuton"
at = [[0, 0, -1], [3, 0, -1]]
```

## 8) 中式八仙桌
```toml
[[part]]
name = "table_8"
priority = 0

[[part.action]]
type = "plane"
block = "china_top"
axis = "y"
mode = "solid"
from = [0, 1, 0]
to = [2, 1, 2]

[[part.action]]
type = "points"
block = "china_leg"
at = [[0, 0, 0], [2, 0, 0], [0, 0, 2], [2, 0, 2]]

[[part.action]]
type = "points"
block = "tea_set"
at = [[1, 2, 1]]
```

## 9) 附魔研究台
```toml
[[part]]
name = "table_9"
priority = 0

[[part.action]]
type = "box"
block = "magic_core"
mode = "solid"
from = [1, 1, 1]
to = [1, 1, 1]

[[part.action]]
type = "box"
block = "bookshelf"
mode = "solid"
from = [0, 0, 0]
to = [2, 1, 0]

[[part.action]]
type = "box"
block = "bookshelf"
mode = "solid"
from = [0, 0, 2]
to = [2, 1, 2]

[[part.action]]
type = "points"
block = "candle"
at = [[0, 2, 1], [2, 2, 1]]
```

## 10) 炼金术台
```toml
[[part]]
name = "table_10"
priority = 0

[[part.action]]
type = "plane"
block = "alchemy_top"
axis = "y"
mode = "solid"
from = [0, 1, 0]
to = [2, 1, 1]

[[part.action]]
type = "points"
block = "alchemy_set"
at = [[0, 2, 0], [1, 2, 0], [2, 2, 0]]

[[part.action]]
type = "points"
block = "alchemy_container"
at = [[0, 0, 0], [2, 0, 0]]
```

## 11) 户外野餐桌
```toml
[[part]]
name = "table_11"
priority = 0

[[part.action]]
type = "plane"
block = "picnic_top"
axis = "y"
mode = "solid"
from = [0, 1, 0]
to = [5, 1, 2]

[[part.action]]
type = "line"
block = "picnic_bench"
from = [0, 0, -1]
to = [5, 0, -1]

[[part.action]]
type = "line"
block = "picnic_bench"
from = [0, 0, 3]
to = [5, 0, 3]

[[part.action]]
type = "points"
block = "picnic_leg"
at = [[0, 0, 1], [5, 0, 1]]
```

## 12) 圆桌近似
```toml
[[part]]
name = "table_12"
priority = 0

[[part.action]]
type = "points"
block = "round_top"
at = [[2, 1, 0], [1, 1, 1], [0, 1, 2], [1, 1, 3], [2, 1, 4], [3, 1, 3], [4, 1, 2], [3, 1, 1]]

[[part.action]]
type = "line"
block = "round_stem"
from = [2, 0, 2]
to = [2, 1, 2]
```

## 推荐 block key
- 台面：`table_top`, `oak_top`, `glass_top`, `low_top`
- 桌腿：`table_leg`, `metal_leg`, `oak_leg`
- 功能件：`drawer`, `tool_item`, `tea_set`, `alchemy_set`
