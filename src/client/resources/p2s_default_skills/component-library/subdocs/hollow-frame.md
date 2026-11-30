---
name: "空心框架"
description: "仅由 12 条棱边组成的线框框架模板。"
---

# 空心框架

以下示例采用标准工作区 `[[part]]` / `[[part.action]]` 片段，可用于 `workspace/*.toml`（`write`）、`set_part` 或 `script`（`ws.load` / `ws.save` / `geo.*`）。

## 线框模板
```toml
[[part]]
name = "hollow_frame"
priority = 0

[[part.action]]
type = "line"
block = "frame"
from = [0, 0, 0]
to = [8, 0, 0]

[[part.action]]
type = "line"
block = "frame"
from = [0, 0, 0]
to = [0, 0, 8]

[[part.action]]
type = "line"
block = "frame"
from = [8, 0, 0]
to = [8, 0, 8]

[[part.action]]
type = "line"
block = "frame"
from = [0, 0, 8]
to = [8, 0, 8]

[[part.action]]
type = "line"
block = "frame"
from = [0, 5, 0]
to = [8, 5, 0]

[[part.action]]
type = "line"
block = "frame"
from = [0, 5, 0]
to = [0, 5, 8]

[[part.action]]
type = "line"
block = "frame"
from = [8, 5, 0]
to = [8, 5, 8]

[[part.action]]
type = "line"
block = "frame"
from = [0, 5, 8]
to = [8, 5, 8]

[[part.action]]
type = "line"
block = "frame"
from = [0, 0, 0]
to = [0, 5, 0]

[[part.action]]
type = "line"
block = "frame"
from = [8, 0, 0]
to = [8, 5, 0]

[[part.action]]
type = "line"
block = "frame"
from = [0, 0, 8]
to = [0, 5, 8]

[[part.action]]
type = "line"
block = "frame"
from = [8, 0, 8]
to = [8, 5, 8]
```
