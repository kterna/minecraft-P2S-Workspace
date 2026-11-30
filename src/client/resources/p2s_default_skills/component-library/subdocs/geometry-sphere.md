---
name: "球体近似"
description: "通过多层环形轮廓近似球体。"
---

# 球体近似

以下示例采用标准工作区 `[[part]]` / `[[part.action]]` 片段，可用于 `workspace/*.toml`（`write`）、`set_part` 或 `script`（`ws.load` / `ws.save` / `geo.*`）。

## 半径 4 分层思路
- `y=0`：最大环。
- `y=±1`：次大环。
- `y=±2`：中环。
- `y=±3`：小环。
- `y=±4`：顶点。

## 示例（节选）
```toml
[[part]]
name = "sphere_r4"
priority = 0

[[part.action]]
type = "points"
block = "shell"
at = [[4, 0, 0], [0, 0, 4], [-4, 0, 0], [0, 0, -4]]

[[part.action]]
type = "points"
block = "shell"
at = [[3, 1, 0], [0, 1, 3], [-3, 1, 0], [0, 1, -3], [3, -1, 0], [0, -1, 3], [-3, -1, 0], [0, -1, -3]]

[[part.action]]
type = "points"
block = "shell"
at = [[0, 4, 0], [0, -4, 0]]
```

## v2 script（推荐）
优先用 `geo.sphere` / `geo.dome` 自动离散，避免手写大量环形点位：
```javascript
var actions = geo.sphere({center: [10, 10, 10], radius: 5, block: "shell", hollow: true});
// 若只需要上半穹顶（默认 hollow=true）：
// var actions = geo.dome({center: [10, 10, 10], radius: 5, block: "shell"});
```

## 迁移说明
- 对应外部项目 `drawSphere/drawEllipsoid` 的近似思想。
