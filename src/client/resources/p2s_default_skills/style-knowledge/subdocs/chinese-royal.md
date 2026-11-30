---
name: "中式皇家"
description: "中式皇家 的体量、材料与动作偏好。"
---

# 中式皇家
以下示例采用标准工作区 `[[part]]` / `[[part.action]]` 片段，可用于 `workspace/*.toml`（`write`）、`set_part` 或 `script`（`ws.load` / `ws.save` / `geo.*`）。


## 体量特征
- 轴线对称、台基与重檐组合

## 材料倾向
- 红柱、青瓦、石基

## 动作偏好
- plane/line 复合檐线 + box 台基

## 立面模板
```toml
[[part]]
name = "chinese_royal_1"
priority = 0

[[part.action]]
type = "box"
block = "main"
mode = "walls"
from = [0, 1, 0]
to = [12, 6, 10]

[[part.action]]
type = "plane"
block = "facade"
axis = "z"
mode = "outline"
from = [0, 1, 0]
to = [12, 6, 0]

[[part.action]]
type = "points"
block = "accent"
at = [[2, 4, 0], [6, 4, 0], [10, 4, 0]]
```
