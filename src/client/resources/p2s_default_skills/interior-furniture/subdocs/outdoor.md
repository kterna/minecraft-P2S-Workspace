---
name: "户外家具模板"
description: "多风格户外家具模板（13+示例），覆盖桌椅、秋千、凉亭、花园装饰、烧烤等。"
---

# 户外家具模板
以下示例采用标准工作区 `[[part]]` / `[[part.action]]` 片段，可用于 `workspace/*.toml`（`write`）、`set_part` 或 `script`（`ws.load` / `ws.save` / `geo.*`）。


## 使用约定
- 支柱优先 `line`，平台/顶棚优先 `plane`，散落装饰用 `points`。

## 1) 小庭院整体
```toml
[[part]]
name = "outdoor_1"
priority = 0

[[part.action]]
type = "plane"
block = "path"
axis = "y"
mode = "solid"
from = [0, 0, 2]
to = [8, 0, 4]

[[part.action]]
type = "box"
block = "planter"
mode = "shell"
from = [1, 0, 1]
to = [3, 1, 3]

[[part.action]]
type = "points"
block = "outdoor_chair"
at = [[5, 0, 1], [6, 0, 1], [5, 0, 6], [6, 0, 6]]
```

## 2) 野餐桌
```toml
[[part]]
name = "outdoor_2"
priority = 0

[[part.action]]
type = "plane"
block = "table_top"
axis = "y"
mode = "solid"
from = [0, 1, 0]
to = [4, 1, 1]

[[part.action]]
type = "line"
block = "bench_front"
from = [0, 0, -1]
to = [4, 0, -1]

[[part.action]]
type = "line"
block = "bench_back"
from = [0, 0, 2]
to = [4, 0, 2]

[[part.action]]
type = "points"
block = "table_leg"
at = [[0, 0, 0], [4, 0, 0]]
```

## 3) 木质躺椅
```toml
[[part]]
name = "outdoor_3"
priority = 0

[[part.action]]
type = "line"
block = "lounge_base"
from = [0, 0, 0]
to = [0, 0, 3]

[[part.action]]
type = "points"
block = "lounge_back"
at = [[0, 1, 0]]

[[part.action]]
type = "points"
block = "lounge_leg"
at = [[0, 0, -1], [0, 0, 4]]
```

## 4) 单人秋千
```toml
[[part]]
name = "outdoor_4"
priority = 0

[[part.action]]
type = "line"
block = "swing_post"
from = [-1, 0, 0]
to = [-1, 3, 0]

[[part.action]]
type = "line"
block = "swing_post"
from = [1, 0, 0]
to = [1, 3, 0]

[[part.action]]
type = "line"
block = "swing_beam"
from = [-1, 3, 0]
to = [1, 3, 0]

[[part.action]]
type = "line"
block = "swing_chain"
from = [0, 3, 0]
to = [0, 2, 0]

[[part.action]]
type = "points"
block = "swing_seat"
at = [[0, 1, 0]]
```

## 5) 双人秋千椅
```toml
[[part]]
name = "outdoor_5"
priority = 0

[[part.action]]
type = "line"
block = "frame"
from = [-2, 0, -1]
to = [-2, 3, -1]

[[part.action]]
type = "line"
block = "frame"
from = [-2, 0, 1]
to = [-2, 3, 1]

[[part.action]]
type = "line"
block = "frame"
from = [2, 0, -1]
to = [2, 3, -1]

[[part.action]]
type = "line"
block = "frame"
from = [2, 0, 1]
to = [2, 3, 1]

[[part.action]]
type = "line"
block = "swing_beam"
from = [-2, 3, 0]
to = [2, 3, 0]

[[part.action]]
type = "line"
block = "swing_chain"
from = [-1, 3, 0]
to = [-1, 2, 0]

[[part.action]]
type = "line"
block = "swing_chain"
from = [1, 3, 0]
to = [1, 2, 0]

[[part.action]]
type = "box"
block = "swing_bench"
mode = "solid"
from = [-1, 1, -1]
to = [1, 1, 0]

[[part.action]]
type = "plane"
block = "swing_back"
axis = "z"
mode = "solid"
from = [-1, 1, -1]
to = [1, 2, -1]
```

## 6) 简易凉亭
```toml
[[part]]
name = "outdoor_6"
priority = 0

[[part.action]]
type = "line"
block = "post"
from = [0, 0, 0]
to = [0, 2, 0]

[[part.action]]
type = "line"
block = "post"
from = [3, 0, 0]
to = [3, 2, 0]

[[part.action]]
type = "line"
block = "post"
from = [0, 0, 3]
to = [0, 2, 3]

[[part.action]]
type = "line"
block = "post"
from = [3, 0, 3]
to = [3, 2, 3]

[[part.action]]
type = "plane"
block = "canopy"
axis = "y"
mode = "solid"
from = [0, 3, 0]
to = [3, 3, 3]
```

## 7) 遮阳伞
```toml
[[part]]
name = "outdoor_7"
priority = 0

[[part.action]]
type = "line"
block = "pole"
from = [0, 0, 0]
to = [0, 2, 0]

[[part.action]]
type = "plane"
block = "umbrella"
axis = "y"
mode = "solid"
from = [-1, 3, -1]
to = [1, 3, 1]

[[part.action]]
type = "points"
block = "pole_top"
at = [[0, 3, 0]]
```

## 8) 藤架/葡萄架
```toml
[[part]]
name = "outdoor_8"
priority = 0

[[part.action]]
type = "line"
block = "post"
from = [0, 0, 0]
to = [0, 2, 0]

[[part.action]]
type = "line"
block = "post"
from = [4, 0, 0]
to = [4, 2, 0]

[[part.action]]
type = "line"
block = "post"
from = [0, 0, 3]
to = [0, 2, 3]

[[part.action]]
type = "line"
block = "post"
from = [4, 0, 3]
to = [4, 2, 3]

[[part.action]]
type = "line"
block = "trellis"
from = [0, 3, 0]
to = [4, 3, 0]

[[part.action]]
type = "line"
block = "trellis"
from = [0, 3, 3]
to = [4, 3, 3]

[[part.action]]
type = "points"
block = "vine_decor"
at = [[1, 2, 0], [2, 2, 3], [3, 2, 1]]
```

## 9) 花盆组合
```toml
[[part]]
name = "outdoor_9"
priority = 0

[[part.action]]
type = "points"
block = "small_pot"
at = [[0, 0, 0], [1, 0, 0], [2, 0, 0]]

[[part.action]]
type = "box"
block = "large_planter"
mode = "shell"
from = [0, 0, 2]
to = [1, 1, 3]

[[part.action]]
type = "points"
block = "tall_plant"
at = [[0, 2, 2]]
```

## 10) 喷泉
```toml
[[part]]
name = "outdoor_10"
priority = 0

[[part.action]]
type = "box"
block = "basin"
mode = "shell"
from = [-2, 0, -2]
to = [2, 1, 2]

[[part.action]]
type = "line"
block = "fountain_pillar"
from = [0, 1, 0]
to = [0, 3, 0]

[[part.action]]
type = "points"
block = "water_top"
at = [[0, 4, 0]]

[[part.action]]
type = "points"
block = "water_fill"
at = [[0, 0, 0], [1, 0, 0], [-1, 0, 0], [0, 0, 1], [0, 0, -1]]
```

## 11) BBQ 烤架
```toml
[[part]]
name = "outdoor_11"
priority = 0

[[part.action]]
type = "box"
block = "grill_body"
mode = "solid"
from = [0, 0, 0]
to = [2, 1, 1]

[[part.action]]
type = "points"
block = "grill_fire"
at = [[1, 2, 0]]

[[part.action]]
type = "points"
block = "grill_grate"
at = [[0, 2, 0], [2, 2, 0]]
```

## 12) 户外壁炉
```toml
[[part]]
name = "outdoor_12"
priority = 0

[[part.action]]
type = "box"
block = "fireplace_body"
mode = "solid"
from = [0, 0, 0]
to = [2, 2, 1]

[[part.action]]
type = "points"
block = "fire"
at = [[1, 0, 1]]

[[part.action]]
type = "line"
block = "chimney"
from = [1, 3, 0]
to = [1, 5, 0]
```

## 13) 鸟浴盆
```toml
[[part]]
name = "outdoor_13"
priority = 0

[[part.action]]
type = "points"
block = "pedestal"
at = [[0, 0, 0]]

[[part.action]]
type = "points"
block = "basin"
at = [[0, 1, 0]]
```

## 推荐 block key
- 支柱/框架：`post`, `pole`, `frame`, `trellis`
- 平面/顶棚：`canopy`, `umbrella`, `table_top`
- 座椅：`swing_seat`, `swing_bench`, `bench_front`, `lounge_base`
- 装饰：`vine_decor`, `small_pot`, `large_planter`, `water_top`, `fire`
