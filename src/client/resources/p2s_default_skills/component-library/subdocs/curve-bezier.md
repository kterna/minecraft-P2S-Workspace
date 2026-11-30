---
name: "曲线离散"
description: "将曲线采样为折线点，再使用 line/points 绘制。"
---

# 曲线离散

以下示例采用标准工作区 `[[part]]` / `[[part.action]]` 片段，可用于 `workspace/*.toml`（`write`）、`set_part` 或 `script`（`ws.load` / `ws.save` / `geo.*`）。

## 采样折线示例
```toml
[[part]]
name = "curve_bezier"
priority = 0

[[part.action]]
type = "line"
block = "curve"
from = [0, 0, 0]
to = [2, 1, 1]

[[part.action]]
type = "line"
block = "curve"
from = [2, 1, 1]
to = [4, 3, 2]

[[part.action]]
type = "line"
block = "curve"
from = [4, 3, 2]
to = [6, 4, 4]

[[part.action]]
type = "line"
block = "curve"
from = [6, 4, 4]
to = [8, 4, 7]

[[part.action]]
type = "points"
block = "curve_ctrl"
at = [[0, 0, 0], [3, 4, 1], [6, 5, 5], [8, 4, 7]]
```

## v2 script（推荐）
用 `geo.bezier` 生成 2–4 控制点贝塞尔曲线，或用 `geo.arch` 直接生成拱门：
```javascript
var curve = geo.bezier({points: [[0, 0, 0], [3, 4, 1], [6, 5, 5], [8, 4, 7]], block: "curve"});
var arch = geo.arch({from: [0, 0, 0], to: [8, 0, 0], height: 4, block: "curve", thickness: 1});
```

## 迁移说明
- 对应外部项目 `drawBezier` 的离散化实现。
