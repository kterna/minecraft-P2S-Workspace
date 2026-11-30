---
name: "椅子模板"
description: "多风格椅子/凳子模板（10+示例），均为可平移复用的局部动作。"
---

# 椅子模板
以下示例采用标准工作区 `[[part]]` / `[[part.action]]` 片段，可用于 `workspace/*.toml`（`write`）、`set_part` 或 `script`（`ws.load` / `ws.save` / `geo.*`）。


## 使用约定
- 所有模板都是局部坐标，默认锚点在椅子前左脚附近。
- 使用时仅需整体平移坐标；旋转 90 度时同步修正 `facing`。

## 1) 现代办公椅
```toml
[[part]]
name = "chair_1"
priority = 0

[[part.action]]
type = "points"
block = "chair_leg"
at = [[0, 0, 0]]

[[part.action]]
type = "plane"
block = "chair_seat"
axis = "y"
mode = "solid"
from = [-1, 1, -1]
to = [1, 1, 1]

[[part.action]]
type = "plane"
block = "chair_back"
axis = "z"
mode = "solid"
from = [-1, 2, -1]
to = [1, 3, -1]

[[part.action]]
type = "points"
block = "chair_wheel"
at = [[-1, 0, -1], [1, 0, -1], [-1, 0, 1], [1, 0, 1]]
```

## 2) 吧台高脚椅
```toml
[[part]]
name = "chair_2"
priority = 0

[[part.action]]
type = "line"
block = "stool_core"
from = [0, 0, 0]
to = [0, 2, 0]

[[part.action]]
type = "plane"
block = "stool_seat"
axis = "y"
mode = "solid"
from = [-1, 3, -1]
to = [1, 3, 1]

[[part.action]]
type = "line"
block = "stool_footrest"
from = [-1, 1, 0]
to = [1, 1, 0]
```

## 3) 现代扶手椅
```toml
[[part]]
name = "chair_3"
priority = 0

[[part.action]]
type = "box"
block = "chair_seat"
mode = "solid"
from = [0, 0, 0]
to = [2, 0, 2]

[[part.action]]
type = "plane"
block = "chair_back"
axis = "z"
mode = "solid"
from = [0, 1, 0]
to = [2, 2, 0]

[[part.action]]
type = "line"
block = "chair_arm"
from = [0, 1, 1]
to = [0, 1, 2]

[[part.action]]
type = "line"
block = "chair_arm"
from = [2, 1, 1]
to = [2, 1, 2]
```

## 4) 橡木餐椅
```toml
[[part]]
name = "chair_4"
priority = 0

[[part.action]]
type = "box"
block = "wood_seat"
mode = "solid"
from = [0, 1, 0]
to = [1, 1, 1]

[[part.action]]
type = "points"
block = "wood_leg"
at = [[0, 0, 0], [1, 0, 0], [0, 0, 1], [1, 0, 1]]

[[part.action]]
type = "plane"
block = "wood_back"
axis = "z"
mode = "solid"
from = [0, 2, 0]
to = [1, 3, 0]
```

## 5) 王座椅
```toml
[[part]]
name = "chair_5"
priority = 0

[[part.action]]
type = "box"
block = "throne_seat"
mode = "solid"
from = [0, 0, 0]
to = [2, 0, 2]

[[part.action]]
type = "box"
block = "throne_back"
mode = "solid"
from = [0, 1, 0]
to = [2, 4, 0]

[[part.action]]
type = "points"
block = "throne_arm"
at = [[0, 1, 2], [2, 1, 2]]

[[part.action]]
type = "points"
block = "throne_gold"
at = [[1, 5, 0]]
```

## 6) 酒馆长凳（双人）
```toml
[[part]]
name = "chair_6"
priority = 0

[[part.action]]
type = "plane"
block = "bench_seat"
axis = "y"
mode = "solid"
from = [0, 1, 0]
to = [3, 1, 0]

[[part.action]]
type = "points"
block = "bench_leg"
at = [[0, 0, 0], [3, 0, 0]]

[[part.action]]
type = "line"
block = "bench_back"
from = [0, 2, -1]
to = [3, 2, -1]
```

## 7) 日式坐垫
```toml
[[part]]
name = "chair_7"
priority = 0

[[part.action]]
type = "plane"
block = "zabuton"
axis = "y"
mode = "solid"
from = [0, 0, 0]
to = [1, 0, 1]

[[part.action]]
type = "points"
block = "zabuton_trim"
at = [[0, 0, 0], [1, 0, 0], [0, 0, 1], [1, 0, 1]]
```

## 8) 中式太师椅
```toml
[[part]]
name = "chair_8"
priority = 0

[[part.action]]
type = "box"
block = "china_seat"
mode = "solid"
from = [0, 1, 0]
to = [1, 1, 1]

[[part.action]]
type = "plane"
block = "china_back"
axis = "z"
mode = "outline"
from = [0, 2, 0]
to = [1, 4, 0]

[[part.action]]
type = "line"
block = "china_arm"
from = [0, 2, 1]
to = [0, 3, 1]

[[part.action]]
type = "line"
block = "china_arm"
from = [1, 2, 1]
to = [1, 3, 1]
```

## 9) 北欧木椅
```toml
[[part]]
name = "chair_9"
priority = 0

[[part.action]]
type = "plane"
block = "nordic_seat"
axis = "y"
mode = "solid"
from = [0, 1, 0]
to = [1, 1, 1]

[[part.action]]
type = "points"
block = "nordic_leg"
at = [[0, 0, 0], [1, 0, 0], [0, 0, 1], [1, 0, 1]]

[[part.action]]
type = "line"
block = "nordic_back"
from = [0, 2, 0]
to = [1, 3, 0]
```

## 10) 工业铁椅
```toml
[[part]]
name = "chair_10"
priority = 0

[[part.action]]
type = "plane"
block = "metal_seat"
axis = "y"
mode = "solid"
from = [0, 1, 0]
to = [1, 1, 1]

[[part.action]]
type = "line"
block = "metal_frame"
from = [0, 0, 0]
to = [0, 2, 0]

[[part.action]]
type = "line"
block = "metal_frame"
from = [1, 0, 1]
to = [1, 2, 1]

[[part.action]]
type = "line"
block = "metal_back"
from = [0, 2, 0]
to = [1, 2, 0]
```

## 11) 户外铁艺椅
```toml
[[part]]
name = "chair_11"
priority = 0

[[part.action]]
type = "plane"
block = "garden_seat"
axis = "y"
mode = "solid"
from = [0, 1, 0]
to = [1, 1, 1]

[[part.action]]
type = "points"
block = "garden_leg"
at = [[0, 0, 0], [1, 0, 0], [0, 0, 1], [1, 0, 1]]

[[part.action]]
type = "plane"
block = "garden_back"
axis = "z"
mode = "outline"
from = [0, 2, 0]
to = [1, 3, 0]
```

## 12) 赛博霓虹椅
```toml
[[part]]
name = "chair_12"
priority = 0

[[part.action]]
type = "box"
block = "cyber_seat"
mode = "solid"
from = [0, 1, 0]
to = [1, 1, 1]

[[part.action]]
type = "plane"
block = "cyber_back"
axis = "z"
mode = "solid"
from = [0, 2, 0]
to = [1, 3, 0]

[[part.action]]
type = "points"
block = "cyber_light"
at = [[0, 2, 1], [1, 2, 1]]
```

## 13) 奇幻水晶椅
```toml
[[part]]
name = "chair_13"
priority = 0

[[part.action]]
type = "box"
block = "crystal_seat"
mode = "solid"
from = [0, 1, 0]
to = [1, 1, 1]

[[part.action]]
type = "line"
block = "crystal_spine"
from = [0, 2, 0]
to = [1, 4, 0]

[[part.action]]
type = "points"
block = "crystal_glow"
at = [[0, 3, 1], [1, 3, 1]]
```

## 14) 长排候客椅（四座）
```toml
[[part]]
name = "chair_14"
priority = 0

[[part.action]]
type = "plane"
block = "row_seat"
axis = "y"
mode = "solid"
from = [0, 1, 0]
to = [7, 1, 1]

[[part.action]]
type = "line"
block = "row_back"
from = [0, 2, 0]
to = [7, 2, 0]

[[part.action]]
type = "points"
block = "row_leg"
at = [[0, 0, 0], [2, 0, 0], [4, 0, 0], [6, 0, 0], [7, 0, 0]]
```

## 推荐 block key
- 现代：`chair_seat`, `chair_back`, `chair_leg`, `chair_wheel`
- 木质：`wood_seat`, `wood_back`, `wood_leg`
- 华丽：`throne_seat`, `throne_back`, `throne_gold`
- 特殊：`cyber_light`, `crystal_glow`
