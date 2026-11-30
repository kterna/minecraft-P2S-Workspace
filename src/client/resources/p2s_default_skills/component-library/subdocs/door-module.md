---
name: "门洞组件"
description: "门洞挖空、门框和门楣的组合模板。"
---

# 门洞组件

以下示例采用标准工作区 `[[part]]` / `[[part.action]]` 片段，可用于 `workspace/*.toml`（`write`）、`set_part` 或 `script`（`ws.load` / `ws.save` / `geo.*`）。

## 门洞 + 门框
```toml
[[part]]
name = "door_module"
priority = 0

[[part.action]]
type = "plane"
block = "air"
axis = "z"
mode = "solid"
from = [3, 1, 0]
to = [4, 3, 0]

[[part.action]]
type = "plane"
block = "door_frame"
axis = "z"
mode = "outline"
from = [2, 1, 0]
to = [5, 4, 0]

[[part.action]]
type = "line"
block = "lintel"
from = [2, 4, 0]
to = [5, 4, 0]
```

## 说明
- 使用前需确认 `air` 在 palette 中映射到 `minecraft:air`。
