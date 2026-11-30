---
name: "环形体近似"
description: "主环路径 + 横截面点位的近似构造。"
---

# 环形体近似

以下示例采用标准工作区 `[[part]]` / `[[part.action]]` 片段，可用于 `workspace/*.toml`（`write`）、`set_part` 或 `script`（`ws.load` / `ws.save` / `geo.*`）。

## 主环路径（节选）
```toml
[[part]]
name = "torus_ring"
priority = 0

[[part.action]]
type = "points"
block = "ring"
at = [[6, 0, 0], [4, 0, 4], [0, 0, 6], [-4, 0, 4], [-6, 0, 0], [-4, 0, -4], [0, 0, -6], [4, 0, -4]]

[[part.action]]
type = "points"
block = "ring"
at = [[6, 1, 0], [4, 1, 4], [0, 1, 6], [-4, 1, 4], [-6, 1, 0], [-4, 1, -4], [0, 1, -6], [4, 1, -4]]

[[part.action]]
type = "points"
block = "ring"
at = [[6, -1, 0], [4, -1, 4], [0, -1, 6], [-4, -1, 4], [-6, -1, 0], [-4, -1, -4], [0, -1, -6], [4, -1, -4]]
```

## v2 script（推荐）
直接调用 `geo.torus({center, major, minor, block})` 生成标准环形体：
```javascript
var actions = geo.torus({center: [10, 6, 10], major: 6, minor: 2, block: "ring"});
```

## 迁移说明
- 对应外部项目 `drawTorus`，该实现偏向视觉近似而非严格数学体。
