---
name: "圆柱近似"
description: "由每层环形点位 + 纵向线段构造圆柱。"
---

# 圆柱近似

以下示例采用标准工作区 `[[part]]` / `[[part.action]]` 片段，可用于 `workspace/*.toml`（`write`）、`set_part` 或 `script`（`ws.load` / `ws.save` / `geo.*`）。

## 半径 3 高 6 模板
```toml
[[part]]
name = "cylinder_r3_h6"
priority = 0

[[part.action]]
type = "points"
block = "shell"
at = [[3, 0, 0], [2, 0, 2], [0, 0, 3], [-2, 0, 2], [-3, 0, 0], [-2, 0, -2], [0, 0, -3], [2, 0, -2]]

[[part.action]]
type = "points"
block = "shell"
at = [[3, 6, 0], [2, 6, 2], [0, 6, 3], [-2, 6, 2], [-3, 6, 0], [-2, 6, -2], [0, 6, -3], [2, 6, -2]]

[[part.action]]
type = "line"
block = "shell"
from = [3, 0, 0]
to = [3, 6, 0]

[[part.action]]
type = "line"
block = "shell"
from = [0, 0, 3]
to = [0, 6, 3]

[[part.action]]
type = "line"
block = "shell"
from = [-3, 0, 0]
to = [-3, 6, 0]

[[part.action]]
type = "line"
block = "shell"
from = [0, 0, -3]
to = [0, 6, -3]
```

## v2 script（推荐）
在 `script` 中直接生成高精度圆柱体动作数组并写入工作区：
```javascript
var doc = ws.load("workspace/main.toml");
doc.parts.push({
  name: "cylinder_r4_h8",
  priority: 0,
  actions: geo.cylinder({base: [8, 0, 8], radius: 4, height: 8, axis: "y", block: "shell", hollow: true})
});
ws.save("workspace/main.toml", doc);
```

## 迁移说明
- 对应外部项目 `drawCylinder` 的离散近似。
