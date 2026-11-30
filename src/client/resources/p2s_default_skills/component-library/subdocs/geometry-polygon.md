---
name: "多边形体"
description: "多边形底面 + 竖向拉伸的模板。"
---

# 多边形体

以下示例采用标准工作区 `[[part]]` / `[[part.action]]` 片段，可用于 `workspace/*.toml`（`write`）、`set_part` 或 `script`（`ws.load` / `ws.save` / `geo.*`）。

## 六边形柱（近似）
```toml
[[part]]
name = "polygon_hex_column"
priority = 0

[[part.action]]
type = "line"
block = "edge"
from = [3, 0, 0]
to = [1, 0, 3]

[[part.action]]
type = "line"
block = "edge"
from = [1, 0, 3]
to = [-1, 0, 3]

[[part.action]]
type = "line"
block = "edge"
from = [-1, 0, 3]
to = [-3, 0, 0]

[[part.action]]
type = "line"
block = "edge"
from = [-3, 0, 0]
to = [-1, 0, -3]

[[part.action]]
type = "line"
block = "edge"
from = [-1, 0, -3]
to = [1, 0, -3]

[[part.action]]
type = "line"
block = "edge"
from = [1, 0, -3]
to = [3, 0, 0]

[[part.action]]
type = "line"
block = "edge"
from = [3, 0, 0]
to = [3, 5, 0]

[[part.action]]
type = "line"
block = "edge"
from = [-3, 0, 0]
to = [-3, 5, 0]
```

## v2 script（推荐）
对于任意正多边形柱/围墙，可在 `script` 中按顶点采样并交给 `geo.fromVoxels` 压缩为线段：
```javascript
var pts = [], r = 5, sides = 6;
for (var i = 0; i < sides; i++) {
  var a1 = (2 * Math.PI * i) / sides, a2 = (2 * Math.PI * ((i + 1) % sides)) / sides;
  for (var t = 0; t <= 8; t++) {
    var x = Math.round(r * (Math.cos(a1) * (1 - t/8) + Math.cos(a2) * (t/8)));
    var z = Math.round(r * (Math.sin(a1) * (1 - t/8) + Math.sin(a2) * (t/8)));
    for (var y = 0; y < 5; y++) pts.push([10 + x, y, 10 + z]);
  }
}
var actions = geo.fromVoxels(pts, "edge");
```

## 迁移说明
- 对应外部项目 `drawPolygon`。
