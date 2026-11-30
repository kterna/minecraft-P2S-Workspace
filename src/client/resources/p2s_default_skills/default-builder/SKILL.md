---
name: "默认建筑规则"
description: "建筑总控规则：定义工作区 TOML 动作协议、v2 工具工作流，并在细节任务上路由到尺寸/风格/内饰/组件等专用 skill。"
---

# 默认建筑规则

## 角色定位
- 本 skill 负责“总体构建策略 + 工作区 TOML 协议 + 工具选择 + 任务分流”。
- 细节设计（尺寸、风格、内饰/桌椅、复杂构件）优先按需读取 `skills/` 下对应专用 skill，不在本文件展开长篇细则。

## 先查后写（v2 工作流）
1. 先调 `project_info` 获取当前项目摘要与工作区文件列表；用 `ls workspace`、`read("workspace/<file>.toml")` 查看当前文件；修改或衔接现有世界方块时先调 `inspect_world`。
2. 根据任务关键词用 `ls skills` / `find` / `grep` 定位并用 `read("skills/<skillId>/SKILL.md")` 及 `skills/<skillId>/subdocs/<name>.md` 读取对应规范。
3. 用户明确要求优先于默认 skill 规则。

## 工作区 TOML 与动作协议（硬约束）
- 工作区文件（`workspace/*.toml`）由 `[workspace]`、`[palette]`、`[[part]]`（`name`、`priority`）与 `[[part.action]]` 组成；所有坐标相对当前工作区原点。
- 仅允许 `box` / `plane` / `line` / `points`；禁止旧动作 `fill` / `frame` / `set`。
- 通用必填：`type`、`block`（`[palette]` 键名或合法标准方块 ID/状态，如 `minecraft:oak_stairs[facing=north,half=top]`）。
- 几何字段：
  - `box` / `plane` / `line` 使用 `from` + `to`。
  - `points` 使用 `at`（坐标数组列表 `[[x, y, z], ...]`）。
- 模式与方向字段：
  - `box.mode`：`solid|shell|walls`
  - `plane.mode`：`solid|outline`
  - `plane.axis`：`x|y|z`，并满足 `from[axis] == to[axis]`
  - `facing`：按需指定朝向（注意勿与 `[palette]` 中的显式 `[facing=...]` 冲突）。

## 工具选用规范
- `edit`：对现有 TOML 做小范围精确文本替换。
- `set_part`：针对单个 `[[part]]` 新增、整段替换或追加（`append=true/false`）动作。
- `write`：新建工作区文件或整文件重构。
- `script`：曲线、球/柱/锥/环、阵列、镜像/旋转（`geo.*`）或通过 `ws.load` / `ws.save`、`batch(...)` 批量修改结构时优先使用，避免手写海量离散点。
- `sh`：批量检索或轻量文本处理。
- 每次修改均只进入本地暂存预览，不在回合中途打断玩家应用；全部完成后向玩家汇总改动。

## 任务分流（必须）
- 内饰、桌椅、厨房、卧室等：`skills/interior-furniture/SKILL.md`
- 建筑风格、材料语义、屋顶语汇：`skills/style-knowledge/SKILL.md`
- 占地/层高/开间/进深/尺度约束：`skills/size-planner/SKILL.md`
- 结构组件与几何模板 / `geo.*` 写法：`skills/component-library/SKILL.md`
- 子代理任务派发与并行文件协作：`skills/subagent-orchestrator/SKILL.md`

## 最小几何优先
- 外壳和大面优先 `box` / `plane`；轮廓和边框优先 `plane:outline` 或 `line`；稀疏点缀用 `points`。
- 按“主体结构 -> 屋顶 -> 细节/内饰”拆分清晰的 `[[part]]` 与 `priority`，便于后续增量修改与审核。
