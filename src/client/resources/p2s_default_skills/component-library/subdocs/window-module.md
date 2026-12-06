---
name: "窗组件"
description: "窗框、玻璃、窗台的可复用模板。"
---

# 窗组件

以下示例采用标准工作区 `[[part]]` / `[[part.action]]` 片段，可用于 `workspace/*.toml`（`write`）、`set_part` 或 `script`（`ws.load` / `ws.save` / `geo.*`）。

## 窗口模板（宽 3 高 3）
```toml
[[part]]
name = "window_module"
priority = 0

[[part.action]]
type = "plane"
block = "window_frame"
axis = "z"
mode = "outline"
from = [0, 1, 0]
to = [2, 3, 0]

[[part.action]]
type = "plane"
block = "window_glass"
axis = "z"
mode = "solid"
from = [1, 2, 0]
to = [1, 2, 0]

[[part.action]]
type = "line"
block = "sill"
from = [0, 1, 1]
to = [2, 1, 1]
```

## 批量放置建议
- 先定义一个局部模板，再通过平移复制到多个立面位置。
- 旋转到其它朝向时，同步修正 `facing`。

## 花盆窗台、玻璃板连接与门灯（玩家纠正过）
- 用木活板门做花盆托板时，写 `half=top,open=false`，花盆放在正上方一格。只改 `facing` 抬不高托板；`half=bottom` 会让花盆和托板之间露缝。镜像立面时一起镜像 `facing`，保持铰链方向一致。
- `*_glass_pane` 的 `north/south/west/east` 连接在应用到世界时会按实际四邻自动重算；不要给整面墙统一写一套连接。写完看实景：邻格是完整实体侧面（砖、灰泥、原木）或另一块玻璃板时才连上，转角可能多一条连接。
- 门灯用 `lantern[hanging=true]` 时，正上方如果是半砖，用 `type=bottom`，让灯具接到半砖底面；再检查雨棚等后写的动作有没有覆盖这块支撑。
- 完整的贴合规则见 `skills/interior-furniture/subdocs/support-rules.md`。
