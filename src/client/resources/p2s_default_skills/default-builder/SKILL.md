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
- `set_part`：针对单个 `[[part]]` 新增、整段替换（`mode="replace"`）或追加（`mode="append"`）动作。
- `write`：新建工作区文件或整文件重构。
- `script`：曲线、球/柱/锥/环、阵列、镜像/旋转（`geo.*`）或通过 `ws.load` / `ws.save`、`batch(...)` 批量修改结构时优先使用，避免手写海量离散点。
- `sh`：批量检索或轻量文本处理。
- 所有通过校验的工作区修改会直接提交并应用到世界（自动记录 Undo 与检查点）；全部完成后向玩家汇总改动。
- 遇到可复用的 Minecraft 机制或玩家纠错，先按提示词里的 Skills 索引（`skills/INDEX.md`）找到对应文档阅读，索引里没有再 `grep` `skills/`；修正并验证后用 `skill_upsert_subdoc` 归档到相应子文档，并用 `index_line` 写明以后什么情况该读它。建筑规则只保存在 Skills 中，不写进持久记忆。

## 常用方块状态约束（简单实用原则）
- 只在必要时显式填写常见核心状态；勿过度猜测冷门或依赖邻接自动生成的属性（如树叶 `distance`、围墙连接、`waterlogged`）。
- 高频常用属性参考：
  - 朝向/轴向：`facing=north|south|east|west|up|down`、`axis=x|y|z`
  - 楼梯/半砖/活板门：`half=top|bottom`、`type=top|bottom|double`、`open=true|false`
  - 门：`facing=...`、`half=lower|upper`、`hinge=left|right`、`open=true|false`
  - 床：`facing=...`、`part=head|foot`
  - 活塞：`facing=...`、`extended=true|false`
  - 激活/点亮态：`lit=true|false`、`powered=true|false`
- 方块 ID 与状态严格校验、无静默回退；不确定某版本属性名或枚举值时先调 `describe_block_state` 查询。
- 改过名的方块：铁链在 1.21.9+ 是 `iron_chain`（更早是 `chain`），矮草在 1.20.3+ 是 `short_grass`（更早是 `grass`）。

## 导入区域与多步重构工作流（仅在用户要求时执行）
- 玩家导入世界选区后只会生成原始 `workspace/captured.toml`（空气不写入文件）与基线，**切勿未经请求自动重构**；当玩家要求整理/重构或分析现有建筑时按以下多步流程执行：
1. 先分析：调 `project_info`、`inspect_world` 与 `read("workspace/captured.toml")` 掌握体量、层次与用料（若项目尚无基线且需捕获现成建筑，可调 `capture_world`）。
2. 分步拆文件：先规划 `update_plan`，再**分多次调用**按语义模块分别写入工作区文件（如 `workspace/terrain.toml`、`workspace/walls.toml`、`workspace/roof.toml`、`workspace/interior.toml`），使用清晰 `[[part]]` 与 `priority`，勿在单次巨大调用中硬塞全部方块。
3. 必要方块校验：调 `verify_capture_equivalence` 校验非空气方块的位置与方块种类是否与基线一致（空气不校验，若存在 `missing`/`extra`/`block_mismatch` 则继续迭代修正）。
4. 程序覆写状态并提交：`verify_capture_equivalence` 返回 `equivalent=true` 后，调 `commit_capture_refactor`（默认 `override_states=true` 会由程序自动保留/覆写基线常见状态差异，并在不破坏现有世界的前提下零写入提交模块化文件）。

## 任务分流（必须）
- 设计体量、立面、屋顶、配色之前：`skills/design-principles/SKILL.md`（12 条核心规则）
- 内饰、桌椅、厨房、卧室等：`skills/interior-furniture/SKILL.md`；摆任何饰品、做桌面、窗台、门灯前读 `skills/interior-furniture/subdocs/support-rules.md`
- 建筑风格、材料语义、屋顶语汇：`skills/style-knowledge/SKILL.md`
- 占地/层高/开间/进深/尺度约束：`skills/size-planner/SKILL.md`
- 结构组件与几何模板 / `geo.*` 写法：`skills/component-library/SKILL.md`
- 子代理任务派发与并行文件协作：`skills/subagent-orchestrator/SKILL.md`

## 最小几何优先
- 外壳和大面优先 `box` / `plane`；轮廓和边框优先 `plane:outline` 或 `line`；稀疏点缀用 `points`。
- 按“主体结构 -> 屋顶 -> 细节/内饰”拆分清晰的 `[[part]]` 与 `priority`，便于后续增量修改与审核。
