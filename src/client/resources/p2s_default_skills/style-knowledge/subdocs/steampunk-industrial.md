---
name: "蒸汽工业"
description: "蒸汽工业 的体量、材料与动作偏好。"
---

# 蒸汽工业
以下示例采用标准工作区 `[[part]]` / `[[part.action]]` 片段，可用于 `workspace/*.toml`（`write`）、`set_part` 或 `script`（`ws.load` / `ws.save` / `geo.*`）。


## 体量特征
- 模块重复、管线外露、机械感构件

## 材料倾向
- 铜色、铁色、砖石

## 动作偏好
- line 管线 + box 设备舱

## 立面模板
```toml
[[part]]
name = "steampunk_industrial_1"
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
