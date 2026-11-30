---
name: "螺旋楼梯"
description: "中心柱 + 台阶点位的螺旋楼梯离散模板。"
---

# 螺旋楼梯

以下示例采用标准工作区 `[[part]]` / `[[part.action]]` 片段，可用于 `workspace/*.toml`（`write`）、`set_part` 或 `script`（`ws.load` / `ws.save` / `geo.*`）。

## 局部模板
```toml
[[part]]
name = "stairs_spiral"
priority = 0

[[part.action]]
type = "line"
block = "core"
from = [0, 0, 0]
to = [0, 6, 0]

[[part.action]]
type = "points"
block = "step"
at = [[1, 0, 0], [1, 1, 1], [0, 2, 1], [-1, 3, 1], [-1, 4, 0], [-1, 5, -1], [0, 6, -1]]
```

## v2 script（推荐）
中心柱 `line` + `geo.spiral({center, radius, height, turns, width, block})` 快速生成螺旋阶梯：
```javascript
var actions = [{type: "line", block: "core", from: [8, 0, 8], to: [8, 8, 8]}]
  .concat(geo.spiral({center: [8, 0, 8], radius: 3, height: 8, turns: 1.5, width: 1, block: "step"}));
```

## 说明
- 适合半径 1-2 的紧凑楼梯。
- 扩大半径时，把 `points` 沿环向外推并增加层级点。
