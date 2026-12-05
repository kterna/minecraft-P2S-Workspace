---
name: "建造审查（audit_build）"
description: "audit_build 的检查项、参数与 world.scan 接口；要改审查规则或加自定义检查时读。"
---

# 建造审查

`audit_build` 不再是固定的 Java 检查，而是运行本技能里的脚本：

1. `subdocs/audit.js`：入口，负责扫描世界、挑选检查、汇总结果；
2. `subdocs/check-*.js`：每个文件注册一个检查，内置的先加载，玩家和 Agent 新建的后加载；
3. 最后执行 `return runAudit(ARGS)`，`ARGS` 就是 `audit_build` 的参数。

## 参数

- `path` / `from`+`to`：审查范围，省略时为所有工作区文件的并集，上限 262144 格；
- `checks`：要跑的检查名数组，可含 `"default"`（全部默认项）或 `"all"`，如 `["default", "file_overlaps"]`；
- `check_lighting: true`：等同于加上 `dark_interiors`；
- `max_issues_per_category`：每类最多列出几条（1–50，默认 12）。

## 内置检查

| 名称 | 默认 | 查什么 |
| --- | --- | --- |
| `unsupported_blocks` | 开 | 原版判定无法存在的方块（火把贴空气、花种在石头上） |
| `broken_multiblocks` | 开 | 门、高草、床缺另一半或不匹配 |
| `floating_islands` | 开 | 与建筑和地面完全没有面接触的方块团 |
| `visual_floating` | 开 | 只靠火把、植物、告示牌、水等无碰撞方块连着的部分，看上去是悬空的 |
| `dark_interiors` | 关 | 有顶、可站立、方块光照为 0 的位置（会刷怪） |
| `file_overlaps` | 关 | 被多个工作区文件同时写入的格子（重叠本身允许，后写的文件生效） |

结果里 `other_checks` 列出没跑的检查；某个检查报错会写进 `check_errors`，其余检查照常出结果。

## 写自定义检查

用 `skill_upsert_subdoc` 新建 `skills/build-audit/subdocs/check-<名字>.js`（`mode: "replace"`，无需 `index_line`）。内置脚本 Agent 不能改；要调整某个内置检查，就用同一个名字注册一个新的，后加载的会覆盖它。

```js
check('roof_gaps', { default: false, description: '屋顶上方漏空的格子' }, function (scan, args) {
  var out = [];
  scan.forEach(function (i, e) {
    if (e.id.indexOf('_stairs') < 0) return;
    var up = scan.cell(scan.offset(i, 0, 1, 0));
    if (up && up.air) out.push({ pos: scan.pos(i), block: e.state, reason: '…' });
  });
  return out;
});
```

## world.scan 接口

主 Agent 的 `script` 里也能直接用：`var s = world.scan({path: 'houses/a.toml', pad: 1, light: true, owners: true})`。

- 范围参数同 `audit_build`；`pad: 1` 多扫一圈外部格子（地面、邻居），`light` 附带方块光照，`owners` 附带每格由哪个工作区文件写入；
- `s.forEach(fn(i, e))`：遍历范围内的非空气格；`s.components(member)`：按面连通分组，返回 `{cells, size, from, to, sample, touches}`；
- `s.cell(i)` / `s.at(x, y, z)`：调色板条目 `{state, id, air, collision, full, fluid, props, unloaded}`；
- `s.pos(i)`、`s.index(x, y, z)`、`s.offset(i, dx, dy, dz)`、`s.inCore(i)`；
- `s.survives(i)`：原版 canSurvive；`s.light(i)`：0–15；`s.owner(i)`：生效的工作区路径；`s.overlaps`：`[格子, 文件序号…]`；
- `s.memo`：同一次审查里各检查共享的缓存；`structuralComponents(scan)`、`partnerProblem(scan, i)` 是 `audit.js` 提供的公共函数。
