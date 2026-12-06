---
name: "悬挂装饰"
description: "从顶部向下延伸的悬挂元素（藤蔓、锁链、吊灯），包括单点悬挂与环形悬挂。"
---

# 悬挂装饰

以下示例采用标准工作区 `[[part]]` / `[[part.action]]` 片段，可用于 `workspace/*.toml`（`write`）、`set_part` 或 `script`（`ws.load` / `ws.save` / `geo.*`）。

## 先看支撑
- 铁链在 1.21.9+ 叫 `minecraft:iron_chain`，更早的版本叫 `minecraft:chain`；拿不准时先 `describe_block_state`。
- 链的顶端要接一块天花整块、下半砖或栅栏；灯笼要写 `hanging=true`，正上方是链或底面完整的方块。上半砖、闭合的上半活板门底面不完整，挂不住。
- 灯笼底离地至少 2 格，不挡头，也不要挂在楼梯落脚点上方。

## 单点悬挂
从一个点向下放置若干方块，模拟藤蔓、锁链等。

```toml
[[part]]
name = "hanging_single"
priority = 0

[[part.action]]
type = "line"
block = "minecraft:iron_chain[axis=y]"
from = [5, 10, 5]
to = [5, 6, 5]

[[part.action]]
type = "points"
block = "minecraft:lantern[hanging=true]"
at = [[5, 5, 5]]
```

## 多条悬挂（垂柳效果）
在同一高度水平扩散多条下垂线段，长度可不等。

```toml
[[part]]
name = "hanging_weeping"
priority = 0

[[part.action]]
type = "line"
block = "oak_leaves"
from = [4, 12, 5]
to = [4, 7, 5]

[[part.action]]
type = "line"
block = "oak_leaves"
from = [5, 12, 4]
to = [5, 8, 4]

[[part.action]]
type = "line"
block = "oak_leaves"
from = [6, 12, 5]
to = [6, 6, 5]

[[part.action]]
type = "line"
block = "oak_leaves"
from = [5, 12, 6]
to = [5, 9, 6]
```

## 环形悬挂
在圆环路径上均匀分布悬挂线段，适合吊灯环或垂柳树冠。

```toml
[[part]]
name = "hanging_ring"
priority = 0

[[part.action]]
type = "line"
block = "minecraft:iron_chain[axis=y]"
from = [6, 10, 0]
to = [6, 7, 0]

[[part.action]]
type = "line"
block = "minecraft:iron_chain[axis=y]"
from = [0, 10, 6]
to = [0, 7, 6]

[[part.action]]
type = "line"
block = "minecraft:iron_chain[axis=y]"
from = [-6, 10, 0]
to = [-6, 8, 0]

[[part.action]]
type = "line"
block = "minecraft:iron_chain[axis=y]"
from = [0, 10, -6]
to = [0, 7, -6]

[[part.action]]
type = "points"
block = "minecraft:lantern[hanging=true]"
at = [[6, 6, 0], [0, 6, 6], [-6, 7, 0], [0, 6, -6]]
```

## 迁移说明
- 对应外部项目 `drawHanging`（单点悬挂）和 `drawHangingRing`（环形悬挂）。
- 原始版本有随机长度变化和摆动参数，这里用预计算的离散点位替代。
