---
name: "line 与 points"
description: "梁柱、轮廓线与细节点位的基础模式。"
---

# line 与 points

以下示例采用标准工作区 `[[part]]` / `[[part.action]]` 片段，可用于 `workspace/*.toml`（`write`）、`set_part` 或 `script`（`ws.load` / `ws.save` / `geo.*`）。

## 梁柱
```toml
[[part]]
name = "line_beam_pillar"
priority = 0

[[part.action]]
type = "line"
block = "pillar"
from = [0, 0, 0]
to = [0, 5, 0]

[[part.action]]
type = "line"
block = "beam"
from = [0, 5, 0]
to = [8, 5, 0]
```

## 点位细节
```toml
[[part]]
name = "points_lights"
priority = 0

[[part.action]]
type = "points"
block = "light"
at = [[1, 4, 1], [7, 4, 1], [1, 4, 7], [7, 4, 7]]
```

## 适用场景
- `line`：边框、扶手、檐口、柱。
- `points`：灯具、铆钉、把手、按钮。
