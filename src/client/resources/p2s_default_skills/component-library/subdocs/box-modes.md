---
name: "box 模式"
description: "solid/shell/walls 的典型用法。"
---

# box 模式

以下示例采用标准工作区 `[[part]]` / `[[part.action]]` 片段，可用于 `workspace/*.toml`（`write`）、`set_part` 或 `script`（`ws.load` / `ws.save` / `geo.*`）。

## solid
```toml
[[part]]
name = "box_solid"
priority = 0

[[part.action]]
type = "box"
block = "main"
mode = "solid"
from = [0, 0, 0]
to = [6, 4, 6]
```

## shell
```toml
[[part]]
name = "box_shell"
priority = 0

[[part.action]]
type = "box"
block = "main"
mode = "shell"
from = [0, 0, 0]
to = [6, 4, 6]
```

## walls
```toml
[[part]]
name = "box_walls"
priority = 0

[[part.action]]
type = "box"
block = "wall"
mode = "walls"
from = [0, 1, 0]
to = [8, 5, 8]
```

## 适用场景
- `solid`：基础体块、平台、楼梯坯体。
- `shell`：中空外壳、箱体设备。
- `walls`：快速拉起四面墙，不带地板和天花。
