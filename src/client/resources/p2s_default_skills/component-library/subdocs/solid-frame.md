---
name: "实心框架"
description: "有厚度的梁柱框架，适合工业或重型风格。"
---

# 实心框架

以下示例采用标准工作区 `[[part]]` / `[[part.action]]` 片段，可用于 `workspace/*.toml`（`write`）、`set_part` 或 `script`（`ws.load` / `ws.save` / `geo.*`）。

## 梁柱模板
```toml
[[part]]
name = "solid_frame"
priority = 0

[[part.action]]
type = "box"
block = "column"
mode = "solid"
from = [0, 0, 0]
to = [0, 5, 0]

[[part.action]]
type = "box"
block = "column"
mode = "solid"
from = [8, 0, 0]
to = [8, 5, 0]

[[part.action]]
type = "box"
block = "column"
mode = "solid"
from = [0, 0, 8]
to = [0, 5, 8]

[[part.action]]
type = "box"
block = "column"
mode = "solid"
from = [8, 0, 8]
to = [8, 5, 8]

[[part.action]]
type = "box"
block = "beam"
mode = "solid"
from = [0, 5, 0]
to = [8, 5, 0]

[[part.action]]
type = "box"
block = "beam"
mode = "solid"
from = [0, 5, 8]
to = [8, 5, 8]

[[part.action]]
type = "box"
block = "beam"
mode = "solid"
from = [0, 5, 0]
to = [0, 5, 8]

[[part.action]]
type = "box"
block = "beam"
mode = "solid"
from = [8, 5, 0]
to = [8, 5, 8]
```
