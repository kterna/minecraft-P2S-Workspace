---
name: "金字塔"
description: "按层收进 box/plane 构造金字塔。"
---

# 金字塔

以下示例采用标准工作区 `[[part]]` / `[[part.action]]` 片段，可用于 `workspace/*.toml`（`write`）、`set_part` 或 `script`（`ws.load` / `ws.save` / `geo.*`）。

## 方形基底模板
```toml
[[part]]
name = "pyramid_square"
priority = 0

[[part.action]]
type = "plane"
block = "stone"
axis = "y"
mode = "solid"
from = [0, 0, 0]
to = [8, 0, 8]

[[part.action]]
type = "plane"
block = "stone"
axis = "y"
mode = "solid"
from = [1, 1, 1]
to = [7, 1, 7]

[[part.action]]
type = "plane"
block = "stone"
axis = "y"
mode = "solid"
from = [2, 2, 2]
to = [6, 2, 6]

[[part.action]]
type = "plane"
block = "stone"
axis = "y"
mode = "solid"
from = [3, 3, 3]
to = [5, 3, 5]

[[part.action]]
type = "points"
block = "stone"
at = [[4, 4, 4]]
```

## v2 script（推荐）
也可用循环配合 `set_part` / `ws.save` 快速生成任意高度方锥/阶梯金字塔：
```javascript
var actions = [];
for (var y = 0; y <= 4; y++) {
  actions.push({type: "plane", block: "stone", axis: "y", mode: "solid", from: [y, y, y], to: [8 - y, y, 8 - y]});
}
```

## 迁移说明
- 对应外部项目 `drawPyramid`。
