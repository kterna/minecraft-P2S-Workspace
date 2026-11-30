---
name: "中世纪哥特"
description: "中世纪哥特 的体量、材料与动作偏好。"
---

# 中世纪哥特
以下示例采用标准工作区 `[[part]]` / `[[part.action]]` 片段，可用于 `workspace/*.toml`（`write`）、`set_part` 或 `script`（`ws.load` / `ws.save` / `geo.*`）。


## 体量特征
- 高挑竖向、尖券窗、强轮廓阴影

## 材料倾向
- 深石材、彩窗、金属

## 动作偏好
- line 竖向分割 + plane:outline 窗框

## 立面模板
```toml
[[part]]
name = "medieval_gothic_1"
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
