# CHANGELOG

## 2026-12-07 v1.2.0 知识库与组件库：预制件库、参考建筑导入、可编辑审查脚本与内置 Skills 重写

本版主题：**知识库与组件库**。新增知识库页、预制件库、参考建筑导入与组件收割、可编辑的 `audit_build` 审查脚本、方案表确认与参考图对比卡，并按公版建筑文献和实测会话重写了内置 Skills。

### 新功能

- **知识库（Knowledge Hub）、`audit_build` 与预制件库**：Studio 新增「知识库」页（Skills / 持久记忆 / 预制件三个子页，`/skills`、`/memory` 直达）、聊天斜杠命令与 1MB 文件编辑器；新增服务端确定性审查工具 `audit_build` 与 `/audit`；新增预制件库（`list_prefabs` / `read_prefab` / `place_prefab` / `extract_prefab`，内置 7 个模块，16 版本旋转/镜像）。
- **持久记忆页重做为分组卡片流**：分「全局记忆 / 项目「名称」」两组，各带容量进度条与注入状态；每条记忆完整换行显示，标注来源（Agent / 我 / 自动提取）与更新时间；支持就地编辑内容、标签和在全局/项目间移动（新增 `MemoryStore.editEntry`，并持久化 `source` 字段）；记忆中的 `skills/…/*.md` 指针可一键跳转到对应文档，目标失效时标红；持久记忆关闭时整页提示「未注入」；写满前提示下一个将被淘汰的条目。
- **Skills 索引改由 Agent 维护**：新增 `skills/INDEX.md`，每行「什么时候读 → 文档路径」，每轮注入主 Agent 与 v2 子 Agent 提示词（`[P2S_SKILLS_INDEX]`）；内置索引覆盖全部默认文档。`skill_upsert_subdoc` 新增 `index_line`，文档尚未登记时必填，写入后自动增改索引行并去重。知识库 Skills 页顶部固定「索引」条目，失效行标红，未登记的子文档可一键补行。持久记忆只放偏好与项目事实，不再存 skills 指针。
- **`audit_build` 改为可扩展的审查脚本**：
  - 新增内置技能 `build-audit`：`subdocs/audit.js` 负责扫描与汇总，每个检查一个 `subdocs/check-*.js`，玩家可在知识库直接编辑；Agent 不能改内置脚本，但可用 `skill_upsert_subdoc` 新建 `check-<名字>.js`，同名检查覆盖内置检查。Skill 子文档因此支持 `.js`（无 frontmatter、不进索引）。
  - 新参数 `checks`（如 `["default", "file_overlaps"]`），`check_lighting` 保留为 `dark_interiors` 的简写；结果附 `other_checks`，单个检查出错只记入 `check_errors`，脚本报错的行号映射回具体文件。
  - 新检查 `visual_floating`（默认开）：只靠火把、植物、告示牌、水等无碰撞方块连着的部分；`file_overlaps`（默认关）：被多个工作区文件同时写入的格子。
  - 服务端新增只读的 `scan_region`：一次返回区域内所有格子的调色板（碰撞、整格、流体、属性）、canSurvive、可选方块光照与每格的写入文件；主 Agent 和子 Agent 的 `script` 里可通过 `world.scan()` 使用。`/audit` 斜杠命令同样走脚本。64³ 区域约 3 秒。
- **参考建筑导入（`list_structures` / `import_structure`）**：读取 `config/p2s_schematics/` 里的 `.litematic`、`.schem`（Sponge v1–v3）、`.nbt`，以及游戏自带的原版结构模板（`vanilla:village/...`、古城、试炼遗迹等，兼容 1.21 前后两种模板字段）。可只看信息，也可导入成工作区文件：每层一个部件，同种方块合并成方框；当前版本没有的方块会跳过并列出，缺的属性会自动去掉。导入后 Agent 可以挑出做工好的细节，用 `extract_prefab` 存成组件。新增技能子文档 `component-library/subdocs/harvest-from-structures.md` 说明收割流程：先 `info_only` 查看，近景拍照，用 `confirm_variants` 请玩家挑选后再提取，并注明来源。解析器是纯 Java 实现，不依赖各版本的 NBT API。
- **导入参考建筑时兼容改名方块**：`chain` ↔ `iron_chain`、`grass` ↔ `short_grass`、`grass_path` ↔ `dirt_path`、旧版告示牌等在当前版本找不到时按改名表换算并保留属性，不再整批跳过。
- **方案表确认（`confirm_variants`）**：批量建多栋建筑前，Agent 发出可编辑的方案表（标题、1～8 列、1～30 行、可选说明），回合暂停；玩家可就地改单元格（Enter 确认、Tab 跳下一格、Esc 取消）、删行、写补充说明后「确认开工」或「取消」，Agent 收到确认后的 Markdown 表（注明保留和改动的行数）并只建这些行。方案表随会话保存，重开游戏后仍可确认；经典聊天界面的选项弹窗同样可用。
- **参考图对比卡（`report_comparison`）**：照参考图建造时，Agent 在 `capture_build_view` 后报告最要紧的 1～3 处差异；聊天中并排显示参考图与实景截图并编号列出差异，点击图片放大。用户粘贴的图片现在会把图片 id 附给模型，`generate_reference_image` 的图生图也能直接引用。
- **脚本构件库 `parts.*`**：每次 `script` 运行前加载 `component-library/subdocs/parts.js` 及玩家/Agent 自建的 `parts-*.js`，提供 `gableRoof`、`hipRoof`、`window`、`door`、`wallWithOpenings`、`stairs`、`chimney`、`floor`、`pillars` 等返回动作数组的函数。加载失败的文件只跳过并在输出中警告；构件内部报错会标出所在文件和行号。旧安装的 `component-library/SKILL.md` 自动升级为含 `parts.*` 说明的新版。
- **工具调用实时进度**：模型还在生成工具参数（长脚本、整份文件、命令）时，进度卡即显示「正在写 script · N 行 · 秒数」，可展开查看最后 8 行；不再在长时间无响应后才出现工具卡片。
- **内置 Skills 知识重写**（提炼自公版建筑文献与 26.3 实测会话）：
  - 新增技能 `design-principles`（建筑设计原理）：12 条核心规则与错误速查，子文档覆盖构图、立面进深（含采光与天井）、屋顶檐口、装饰与配色；来源为维特鲁威、Parker、Chevreul、Crane、Morse 等公版书，方块尺度为改编。
  - `interior-furniture`：桌椅床柜、厨房、浴室、照明、户外全部改用真实方块状态写法；新增 `support-rules.md`（家具表面高度、悬挂灯与花盆/地毯的支撑条件、门前净空）与 `room-planning.md`（房间布局顺序与动线）。修正实测中的错误知识：灯笼不能挂在上半砖或闭合上半活板门下、花盆/地毯/蜡烛不能放在下半砖上、刷怪只看方块光照为 0（1.18+）、玻璃板连接由放置后自动重算。
  - `style-knowledge`：重写日式民居、神社、中式官式与园林、哥特、中世纪乡村，新增中式民居（合院 / 徽派 / 吊脚楼）；`size-planner` 层高与比例规则重写；`component-library` 补充「什么值得做成预制件」与验收清单，悬挂装饰改用 `iron_chain`。
  - 已有安装中未改动过的文档会自动升级；改动过的文档保持不变，新文档的索引行需手动并入 `skills/INDEX.md`。
- **放置后按邻居重算连接状态（16 版本）**：每次应用、撤销、重做后，对写入的方块调用原版 `updateFromNeighbourShapes` 重算栅栏 / 玻璃板 / 墙连接、楼梯拐角、红石线等属性（最多两轮，楼梯拐角可连锁收敛），覆盖 TOML 中写错的连接属性；重算结果若变成别的方块则忽略。
- **组件预览改为原版贴图**：从游戏 jar 内的 blockstate / 模型 JSON 解析每种方块的贴图（含原木轴向、门上下半、植物十字模型、草与树叶染色），按方块状态近似绘制楼梯（含转角）、台阶、玻璃板 / 铁栏杆、栅栏与栅栏门、墙、门、活板门、地毯、火把、灯笼、锁链等形状，按原版明暗着色并剔除被遮挡的面；渲染在后台线程完成，不卡界面。找不到贴图的方块（模组方块）退回纯色。
- **知识库组件分组**：组件按实际分类分组，支持旋转形体预览；建造知识归档到 Skills，项目内未指定范围的记忆默认写入项目。
- **实景自检（`capture_build_view`）**：支持局部取景、多组自定义机位、看向点、视场和输出分辨率；默认三个视角拼成一行 1×3，不再留空格；画面平均亮度过低时返回 `lighting: "dark"` 提示（不强制改时间或去雾）。
- **模型设置**：主模型和生图设置支持基础 API 地址；模型列表返回 Token 限制时可自动填写；生图独立选模型，示例地址收进输入框提示。

### 改进

- **历史图片改为常驻上下文（对齐 Claude Code / Codex）**：去掉「只给最近 3 条含图消息发送完整图像」的滑动窗口。原来每来一张新截图，最旧的一张就会变成占位，导致之前缓存的提示词前缀失效（26.3 实测这一轮缓存命中率从 99% 掉到 10%）。现在历史图片原样保留，离开上下文只通过压缩（被摘要的部分只保留图片 id 与尺寸等文字信息）。另加兜底：含图消息超过 20 条时，最旧的图片按 10 条一批降级为占位，不再每轮滑动。图片入库时长边上限由 2048 调整为 2000px，满足 Anthropic 多图请求限制。
- **请求体积**：自检截图超过 160 KB 且 JPEG 能省下四分之一以上时改存 JPEG；历史图片在按条数（20 条）兜底之外再按体积分桶（每桶 2 MB，只发送最近两桶），截图多的长会话不再每轮重传 4～5 MB。
- **项目文件瘦身**：项目 JSON 改为紧凑输出；撤销/重做栈拆到 `projects/<id>.history.json.gz`（gzip），其中世界快照改为「调色板 + 坐标数组」紧凑格式。旧格式（栈内联在项目 JSON、逐方块对象快照）照常读取，下次保存时自动迁移；被旧版本模组改写过的项目继续使用其内联栈。
- **工具易用性（26.3 实测反馈）**：`find` 兼容模型常用的 `glob` / `name` 参数名；`audit_build` 不传范围时默认审查所有工作区文件的并集（而不是可能远超 262144 方块上限的整个选区），超限时报出实际尺寸并列出可逐个审查的工作区路径；脚本 `batch` 失败项也带 `result: {ok:false, error}`，`q.result.xxx` 不再抛 `TypeError`，工具说明补充返回结构示例。
- **未声明的工具参数会被指出**：工具调用（含脚本内 `tools.*`）带了 schema 里没有的参数时，结果附带 `ignored_arguments`，脚本控制台也会给出警告，不再静默忽略。
- **脚本语法错误更好定位**：报错附带列号和出错位置附近的代码；遇到 Rhino 不支持的箭头函数 `...rest` 参数或 `f(...args)` 展开调用时直接给出改写提示。
- **`extract_prefab` 支持 `front_facing` 与 `anchor`**：之前传入的正面朝向会被静默丢弃、锚点固定为底面中心；现在都会写进预制件头部，锚点超出范围会报错。
- **重叠警告不再误报共用柱**：多个部件在同一格写入完全相同的方块（如两段墙共用的角柱）视为接缝，不再计入覆盖数。
- **3D 预览操作**：中键由「重置视角」改为拖动平移；滚轮改为摄像机前后移动，靠近后旋转中心随摄像机继续前进，不再受最近 4 格、最远 512～1024 格的限制（最远 4096 格）；视角预设按钮仍可回到默认取景。
- **游戏内右上角提示**：只在 AI 运行、等待选择、有待审阅改动或手持选区工具时常驻；其他状态变化（如运行结束）只显示 6 秒后淡出，不再一直挂着。

### 修复

- **记忆存储修复**：
  - 不填 key 时自动生成的 key 改为「ASCII 前缀 + 文本哈希」，修复纯中文记忆互相覆盖；
  - 记忆开头的数字（如 `2x2…`、`1.21…`）不再被当作列表符号删掉；
  - 写满后改为淘汰最久未更新的条目，并在 `memory_upsert` 结果、`/remember` 与知识库里明确列出被淘汰的条目；默认上限由全局 8 / 项目 16 提高到 16 / 24，配置上限钳制到 64；
  - 删除按 key 优先匹配，不再误删同文本的其他条目；记忆 JSON 损坏时先备份为 `*.corrupt-<时间戳>.json` 再写入；
  - legacy 自动抽取改为增量合并，不再冲掉并发的手动修改，也不再把 `[key]` 写进正文；注入提示词时不再二次截断尾部的 skills 路径，并取最近更新的 N 条。
- **Skills 修复**：
  - 修复默认模板哈希清单包含当前版本哈希，导致 10 个默认文件在每次读取（含每帧渲染）时被反复重写；模板同步改为每次启动一次，读取路径不再抛异常；
  - 删除内置 Skill / 子文档改为隐藏（`config/p2s_skills/hidden_defaults.json`），可一键恢复默认；
  - `skill_upsert_subdoc` 修复 `subdocs/../` 越界写入，禁止整篇替换内置子文档，追加时剥离重复 frontmatter，replace 保留原标题，新建技能失败不再留下空目录，支持带 BOM 的文件。
- **Agent 接入**：关闭持久记忆时提示词不再要求调用不存在的记忆工具；`/skill:<id>` 在 v2 工具集下真正生效（提示词注明当前技能）；子 Agent 提示词注入只读的持久记忆；`/remember` 在记忆关闭时给出提示；提示词示例路径改为实际存在的 `roof-gable.md`。
- **预制件修复**：
  - 同一预制件多次放入同一文件不再互相覆盖（自动生成不重名部件），覆盖已有部件需显式 `replace_existing=true`；
  - `extract_prefab` 限制在项目或选区内并校验坐标范围，修复极端坐标导致服务器线程死循环；提取保留完整方块状态（告示牌朝向、树叶 persistent、连接状态、含水等）；
  - 新增 `overwrite` 参数，内置预制件不会被 Agent 覆盖；删除内置预制件改为隐藏（`config/p2s_prefabs/hidden_defaults.json`）；
  - 预制件 id 统一为相对路径；`palette_override` 校验未知键并兼容属性；`[prefab]` 头部支持多行数组、注释与转义；修复内置 `doors/arch-oak-entry` 门下方悬空。
  - 默认子 Agent 可使用预制件：`general-planner` 可查阅（`list_prefabs` / `read_prefab`），`patch-planner` 还可 `place_prefab`；未改动过的旧版 profile 会自动升级。
- **知识库界面**：未保存修改在切换文档、切换页面、关闭工作台时统一提示保存 / 放弃 / 取消；删除与清空全部二次确认，修复「新建子文档」时按钮实为「删除技能」、「清空记忆」无视搜索条件的问题；Ctrl+S 保存后保留光标与滚动；Agent 写入后列表自动刷新，同一文档被外部修改时提示重新加载；去掉每帧读盘；窄窗口自动切换单栏布局；补齐中英文本地化。
- **知识库组件修复**：内置组件预览一直显示「暂无预览」：预览器不认识组件 TOML 里「色板键 + 状态」写法（如 `frame[axis=y]`），现按放置时的规则解析；预览失败时显示具体错误。内置组件的名称、描述与分类标题（含新增的围墙、门楼、灯具）改为中英文本地化，聊天 `/prefab:` 补全同样显示本地化名称；改过名的内置组件仍显示自己的名称。
- **脚本里嵌套运行脚本**：脚本中调用 `audit_build` 等内部再跑脚本的工具不再报 `SecurityException`（Rhino 上下文复用导致重复设置 ClassShutter）；嵌套脚本改在独立线程运行。
- **Windows 存档偶发失败**：工作区目录与项目文件的替换遇到杀毒或索引短暂占用时会退避重试，脚本里连续多次 `place_prefab` 不再随机报 `Failed saving project`；失败信息也带上异常类型。

### 测试与构建

- **测试**：修复 `GeoTest` 在未初始化注册表时调用方块状态变换、导致同一 JVM 里之后需要注册表的测试全部失败；新增 `MemoryStoreTest`、`SkillStoreKnowledgeTest`、`PrefabLibraryTest`、`PrefabPreviewTest`、`VariantTableTest`、`PartsLibraryTest`、`StructureFileTest`；扩展 `ClientPersistentMemoryManagerTest`、`AgentToolsV2Test`、`ScriptSandboxTest`（脚本内嵌套运行脚本）、`WorldCaptureEngineTest`（共用方块不算覆盖）。
- **构建**：`gradle.properties` 的 Gradle 堆内存由 2G 提高到 4G（`-Xmx4G -XX:MaxMetaspaceSize=1G`），避免 16 版本并行构建时守护进程因 GC 抖动退出。

## 2026-12-03 v1.1.5 液态玻璃 UI、建造后实景拍照视觉自检、三层自演化知识库与模型拉取

- **全 16 版本液态玻璃 Studio UI 与三套玻璃专属主题**：
  - 新增 `LiquidGlassPainter`（基于 16 版本通用的 `P2SGfx.drawImage` 动态纹理管线，实现无自定义着色器冲突、兼容 Sodium/Iris 的 SDF 抗锯齿圆角、左上→右下方向性菲涅耳银白高光描边与曲面玻璃折射光泽，并将全兼容层纹理缓存上限提升至 `256`）；
  - 为 `1.21` / `1.21.1`（`processBlurEffect(delta)`）、`1.21.4`（`processBlurEffect()`）、`1.21.8` / `1.21.11` / `26.1–26.3`（`blurBeforeThisStratum()`）接入原生菜单高斯模糊背景，含右侧 3D 区域预览页面保持预览视口清晰无模糊；拆出 `compat/gfx/v1_20_1` 并修复 `1.20.1`/`1.21` 纹理绘制 Alpha 混合；
  - 内置主题扩展至 11 套，新增 **暮紫玫瑰 (`liquid-rose`)**、**黑曜冷晶 (`liquid-obsidian`)**、**冰川白晶 (`liquid-frost`)**；新增持久化开关 `liquidGlass`（默认开启），支持在顶栏紧凑双列外观弹窗与「通用与外观主题」页实时一键切换；修复打开工作台时右上角 HUD 胶囊透底及外观弹窗展开时的 Tooltip 重叠。
- **建造后实景拍照视觉自检闭环（`capture_build_view`）**：
  - 为全 16 版本补齐 `P2SGfx.captureFramebuffer` 3D 帧缓冲读帧兼容层（新增 `compat/gfx/v26_2` 适配 `26.2+` `GameRenderer.mainRenderTarget()`），结合 `OrbitCamera` 临时无偏心全屏机位快照与自动还原，在不干扰玩家视角的前提下抓取纯净 3D 建筑实景（默认隐藏选区线框与 UI/HUD）；
  - 新增仅主 Agent 可调用的 `capture_build_view` 工具（单轮上限 3 次，子 Agent 与脚本禁用），支持自定义单视角或默认 **2×2 带方向角标四视角拼图（`ISO SE` / `ISO NW` / `FRONT` / `TOP PLAN`）**，自动以多模态视觉附件回传主模型对照参考图/用户需求自查返工，并归档图库与在对话流内联渲染实景卡片。
- **三层持久化记忆索引与自演化 Skills 知识库**：
  - 明确三层边界：全局规则（`extraInstructions`）仅玩家可改；持久记忆（`MemoryStore`）注入 System Prompt 并由主 Agent 通过增量工具 `memory_upsert` / `memory_remove` 维护知识索引指针、技能用法与稳定偏好（V2 下停用整桶覆写）；
  - 新增受控工具 `skill_upsert_subdoc`，支持按 Skills YAML frontmatter 规范将纠错经验（如屋顶楼梯朝向）或可复用 Minecraft 机制（如甘蔗种植条件）自动沉淀至对应 `skills/<id>/subdocs/*.md`（可按需新建自定义技能，禁止覆写现有 `SKILL.md` 与路径穿越），并在 System Prompt 契约中指导主 Agent 事前主动 `ls`/`find`/`grep`/`read` 检索、事后校验沉淀并回写索引。
- **模型列表拉取、协议示例 URL 与右侧预览精简**：
  - 新增 `ModelListClient` 与设置页可搜索内联模型选择器，支持主 LLM 与图像生成模型一键请求 `/models` 接口拉取模型列表；
  - 主模型与生图模型均随当前传输协议动态展示示例 URL 并提供「填入示例」快捷按钮；移除右侧预览「区域视角/玩家视角」双模式切换，统一保留单一区域环绕预览。
- **剪贴板外部图片粘贴与图像工坊修复**：
  - 修复 Minecraft `java.awt.headless=true` 下 Windows 无法粘贴剪贴板图片的问题，支持截图、资源管理器 `Ctrl+C` 复制的外部图片文件（`.png/.jpg/.bmp/.gif/.webp`）与 Win11 复制路径（Linux 支持 `text/uri-list`，macOS 支持 `osascript`），并补齐输入框文本粘贴回退；
  - 修复 `WbImageStudioView` / `WbChatView` 中 6 处误用 `"bg"` 主题色键导致打开图像工坊抛出 `IllegalArgumentException: Unknown P2S theme color: bg` 的崩溃问题。
- **验证与测试**：新增 `PersistentKnowledgeToolsTest`、`LiquidGlassPainterTest`、`BuildViewCaptureTest`、`ModelListClientTest`，通过 `1.13.2`、`1.16.5`、`1.20.1`、`1.21`、`1.21.4`、`1.21.8`、`1.21.11`、`26.1`、`26.2`、`26.3` 跨版本编译、245 项单元测试及 MC `1.21` 实机端到端视觉闭环验证。

## 2026-12-03 v1.1.4 修复大工作区同步数据包超 32767 字符断连问题

- **严格遵守 32767 字符线缆上限**：修复 `S2CSessionSyncPayload` 在当前工作区 TOML 超过 32,767 字符（如 42KB）时因上限设为 65,536 而跳过 GZIP 压缩、导致运行环境触发 `EncoderException: String too big (max 32767)` 并踢出客户端的问题；同步收紧 `C2SSessionActionPayload`（增加超限自动 `@p2s-gzip@` 压缩/解压）与 `S2CToolBridgePayload.MAX_RESPONSE_CHARS` 至 `32767`，并为 `encodeLargeJson` 补齐 UTF-8 字节长度校验与安全回退。
- **单元测试加固**：在 `PacketBridgeSafetyTest` 中新增 >42KB `currentWorkspaceToml` 压缩往返与全字段 `<= 32767` 断言，通过 MC `1.16.5`、`1.21`、`26.2` 编译与全量单元测试。

## 2026-12-02 v1.1.3 图像输入与图像工坊、直接执行工作流及 26.3/构建兼容性修复

- **聊天图片粘贴与四协议多模态发送**：对话构建页支持 `Ctrl+V` / 按钮直接粘贴剪贴板图片（单条最多 4 张，支持纯图或图文混发、缩略图预览、大图 Lightbox 放大与单张移除）；`OpenAI Chat Completions`、`OpenAI Responses`、`Anthropic Messages`、`Google Gemini` 四套传输协议统一支持多模态图片编码，按需从本地 `config/p2s_images_v1/` 读取 base64（仅最近 3 条含图消息携带完整图像数据，会话 JSON 只存图片元数据不存 base64）。
- **独立 Studio 页面「图像工坊」（`Alt+2`）**：在 Studio 新增独立「图像工坊」阶段（`WbImageStudioView`），支持「文生图」与「图生图」（支持粘贴或图库选入最多 4 张参考底图、重绘幅度滑块、原图/成图并排对比切换、大图 Lightbox、同参数重生成、一键「引用到对话建造」与可筛选历史图库 `全部 / 文生图 / 图生图 / Agent`）；异步独立生图不阻塞主对话 Agent。
- **三协议生图客户端与设置页配置**：新增 `ImageGenClient`（支持 `OpenAI Images` `/images/generations` & `/images/edits`、`Gemini Native` `generateContent`、`OpenAI Chat` 兼容生图网关），在「系统设置 → LLM」新增「图像生成模型」配置卡片（URL/Key 留空自动继承主模型）。
- **Agent `generate_reference_image` 工具**：启用生图并开启「允许 Agent 自主生图」时动态暴露（关闭零 schema 开销，单轮上限 2 次），支持文生图与图生图，产物自动归档到图库并在聊天时间线渲染内嵌参考图卡片（支持一键引用到输入框或进入图像工坊继续图生图），同时以多模态工具结果直接回传主模型辅助建造。
- **全 16 版本动态 GPU 纹理渲染**：为 `1.13.2`–`26.3` 全部 10 套 `compat/gfx` 渲染层补齐 `P2SGfx.drawImage` / `releaseImage` / `clearImageCache`（按版本正确区分 `NativeImage.setPixelRGBA` ABGR 与 `setPixel` ARGB 字节序及 `RenderType` / `RenderPipelines` / `Identifier` 差异）。
- **直接执行工作流与 Studio 精简**：移除原先外挂在 Agent 循环之外的“暂存（staging）→ 待审队列 → Apply/Discard → 伪造用户审批续聊”状态机，回归纯粹的 `pi-agent-core` 工具执行循环；所有通过校验的工作区写入直接提交并即时应用到 Minecraft 世界，自动记录组合感知的 `Undo`/`Redo` 与 `Checkpoint`；移除独立的「待审变更」页面与过时审批开关，文件内联编辑改为直接「保存并应用」。
- **MC 26.3 鼠标点击与跨平台 Gradle/IDEA 构建修复**：在 26.3 兼容层改用 `P2SInputCompat` 统一处理 SDL3 鼠标按键常量，修复 26.3 界面点不动的问题；移除 `gradle.properties` 中硬编码的 NAS JDK 路径，接入 Foojay toolchain 自动解析并支持本地版本过滤与多版本 IDEA 运行配置。
- **测试与实机验收**：补齐多模态/图像工坊/直接执行单元测试（`ImageGenClientTest`、`ImageStoreTest`、`LlmMessageTest`、`AgentToolsV2Test` 等全绿）及 MC `1.21` `--suite edge-ux` 实机验收闭环。

## 2026-12-01 v1.1.2 多文件合成撤销、预览闪退修复与 Studio 交互稳定性加固

- **预览渲染闪退修复（1.15.2–1.21.11）**：修复待审预览同时包含半透明虚影方块与拆除/空气雕刻线框时，因复用已冲刷的 `RenderType.lines()` `VertexConsumer` 引发 `IllegalStateException: Not building!` 客户端崩溃的问题；`GhostBlockRenderer` 改为先虚影方块、后线框两趟批处理绘制。
- **多文件合成、空气雕刻与撤销/重做**：修复多文件同坐标优先级叠加、显式 `minecraft:air` 空气雕刻与 `buildPreviewSnapshot`/`propose_patch`/`stage_workspace_file` 的组合语义一致性；撤销与重做改为组合感知（恢复真实地表地形与被雕刻方块，同时不覆盖更高优先级文件的重叠区域）。
- **Studio 工作台 UI 与大文件体验**：
  - 修复 LLM 设置滚动区命中裁剪、连续多次修改 URL 保存及状态栏高度抖动问题；
  - 工作区文件编辑器与审阅 Diff 统一切换为不截断的 `workspace_text`，修复大文件（>12KB）编辑截断、丢弃暂存后缓存脏数据及文件重命名参数错误；
  - 优化 `LineDiff` 公共首尾行裁剪，大文件局部修改精确展示增量差异而不退化为整文件替换；
  - 修复窄屏聊天输入区文字溢出、全屏预览 `Esc` 优先还原及隐藏输入框焦点残留导致的吞键/`O` 键失效；修复 `1.21.11`–`26.3` 代理对字符输入处理。
- **安全边界、协议传输与沙箱健壮性**：修复 `SkillStore` 路径校验、服务端项目/选区/回滚状态一致性、`WorldCaptureEngine` 选区体积溢出检查与重复重构 `_state_overrides` 优先级饱和、几何动作空腔迭代性能、`ScriptSandbox` 并发取消信号透传、`OverlayFs` 提交取消检查以及 `Anthropic`/`Gemini`/`OpenAI Responses`/SSE 流式传输边界问题。
- **实机边界验收**：新增 MC `1.21` 实机 `--suite edge-ux` 验收套件，覆盖窄屏缩放、LLM 连续保存与请求落地、真实地形叠加雕刻 Undo/Redo、>42KB 跨桥传输内联编辑及捕获重构全流程。

## 2026-11-30 v1.1.1 选区导入重构、常用方块状态支持与联机稳定性修复

- **选区导入与分类重构工作流**：项目列表新增“导入选区（Import Area）”入口（提取非空气方块并贪心合并为 `captured.toml`，不自动触发 Agent），新增 `capture_world`、`verify_capture_equivalence`、`commit_capture_refactor` 多步重构工作流，仅严格校验必要非空气方块与方块 ID，并支持通过 `_state_overrides` 程序化覆写常见方块状态。
- **方块状态严格校验与常用属性收敛**：新增多版本 `describe_block_state` 查询与严格 BlockState 校验（错误属性不回退直接报错），并将内置 `default-builder` 技能指南收敛为常见实用方块状态（方向、朝向、半砖/楼梯/门/床/活塞及激活态等）。
- **联机分包与异常停止修复**：修复 `s2c_tool_bridge` 及 S2C 自定义负载按 UTF-8 字节上限编码的 `EncoderException` 并接入 `BridgeDownloads` 分块下行传输；修复时间线滚出可视区误点停止、非主动取消误判 `ABORTED` 与未改动服务端时停止提示误导等问题。
- **预览缩放与默认技能**：扩大工作台右侧世界选区预览摄像头缩放上限，升级内置默认技能至 v2 并同步哈希迁移清单。

## 2026-11-30 v1.1.0 多版本支持与 CI 自动发布

- 将共享核心与 11 个可切换兼容层统一到单仓库多版本构建体系（[settings.json](settings.json)），覆盖 `1.13.2`（LegacyFabric v2，无需 Fabric API）、`1.14.4`、`1.15.2`、`1.16.5`、`1.17.1`、`1.18.2`、`1.19.2`、`1.20.1`、`1.21`、`1.21.1`、`1.21.4`、`1.21.8`、`1.21.11`、`26.1`、`26.2`、`26.3` 共 16 个 Minecraft 目标版本；`26.2` 及以上默认打开按键调整为 `K` 以避开原版 `key.friends` 冲突。
- 发布版本升级到 `1.1.0`，并完善 GitHub Actions 构建与 `v*` tag 自动发版工作流（多 JDK 8/21/25 工具链、CI 仓库镜像隔离、16 版本构建与产物校验）。

## 2026-11-29 Studio 工作台与持久化记忆

- 新增全屏 P2S Studio 工作台，集成聊天、审阅、工作区文件、项目、会话与统一设置，并在聊天/审阅/文件视图右侧提供可调整比例的独立选区视角预览窗（预览期间隐藏本地玩家以免遮挡）。
- 主 Agent 与压缩流程接入持久化记忆：支持将长期偏好和项目事实跨压缩、跨会话保存与恢复，并优化项目列表详情查看与打开交互及技能子文档树展示。

## 2026-11-27 界面主题

- 聊天、设置、项目和会话列表、检查点、技能编辑器、HUD 及自绘控件支持八套主题。可从工作台「⋯ → 外观」预览并点选内置和玩家主题，也可从设置或 `/p2s theme <id>` 即时切换。玩家可在 `config/p2s_themes/` 新增或覆盖主题，用 `/p2s theme reload` 热重载。

## 2026-11-26 审批续聊与上下文

- 移除固定 40 条消息上限；压缩随模型窗口触发，保留首条任务、近期完整工具回合和结构化摘要。审批后沿用会话历史，模型回复上下文超限时可自动压缩并重试一次。
- 会话存档另存压缩位置，可恢复完整历史；LLM 设置把用户附加要求和内置工具提示分开。

## 2026-11-26 多 Agent 协作与工作区

- 委派时可分配独占文件，主 Agent 能等待子任务，并能查看它实际拥有的工具。内置规划 profile 可以查看世界，通用规划保持只读。
- 整份替换文件要校验暂存版本；创建时读取 TOML 头部的原点、尺寸和类型，服务端验证通过后再保存。
- 多文件审批后的反馈包含校验警告原文。

## 2026-11-26 诊断导出与审阅提示

- 聊天面板和 `/p2s export` 可导出当前会话、完整工作区的提交/暂存版本、筛选日志和脱敏配置。
- 有多个文件待审时，编辑区的应用按钮显示当前序号和总数，悬停可见 Shift 全部应用提示。

## 2026-11-26 原生 LLM 连接

- LLM 设置可选择 Chat Completions、Responses、Anthropic Messages、Gemini、Vertex、Bedrock Converse 或 Mistral Chat，并设置思考等级与可选温度。子任务和压缩沿用主连接。
- 会话保存协议所需的工具关联信息及签名。恢复同一连接和模型的会话后可继续工具循环。旧会话继续读取。
- Bedrock 支持区域端点、SigV4 和临时会话令牌。Vertex 可使用自行管理的访问令牌。

## 2026-11-25 LLM 请求参数
- 不再在每个请求里写死 `temperature: 0.4`。开了思考的 Claude（例如经 New API 网关）因此不再返回 400。需要固定温度时，在 `config/p2s_client.json` 写顶层 `"temperature"`。
- 可选顶层 `"maxTokens"`：OpenAI 官方地址发 `max_completion_tokens`，其他兼容服务发 `max_tokens`；不写就不发。
- 模型返回的思考文本（`reasoning_content`）随会话一起保存；DeepSeek 地址下会按其要求在每条助手消息里回传。

## 2026-11-25 工具 v2 与脚本
- Agent 默认改用 v2 工具集：统一的虚拟文件系统（`workspace/`、`skills/`、`agents/`）加 `ls` `read` `grep` `find` `edit` `write` `set_part` `move` `delete` `project_info` `inspect_world` `ask_user` `task` 等工具；`config/p2s_client.json` 中 `"toolset": "legacy"` 可切回原 21 个工具。
- 新增 `script`：在沙箱中运行 JavaScript，可批量调用工具、只返回结果，也可用 `ws` / `geo` 程序化编辑工作区（穹顶、球体、拱、螺旋等）；脚本失败不留下任何改动。
- 新增 `sh`：类 bash 命令行（管道、`grep`、`sed -i`、`diff` 等）直接批处理工作区文本，任一步失败则不写入。
- 新增 `inspect_world`：读取项目范围内世界里实际的方块。
- 所有修改先暂存，一轮结束后统一审批；还有文件待审批时 Agent 不会继续，全部处理后一次性收到结果。Shift+点击应用可一次应用全部。
- 其他模组可以通过 `p2s-tools` 入口注册工具。
- 大工作区文件不再受单个数据包大小限制。

## 2026-11-25 Agent 重构：换用 pi-agent-core 结构的核心
- 主 Agent 和子 Agent 改由同一个移植自 pi-agent-core 的核心驱动（`Agent` / `AgentLoop` / 事件流 / 工具钩子 / 插话与排队队列），原手写主循环和 `LLMService` 删除。
- 聊天面板新增停止：Agent 运行且输入框为空时，发送按钮变为 `■`。停止会中断模型请求和未开始的工具，已发往服务端的操作可能已生效。
- Agent 运行中也能继续发消息，消息在当前步骤结束后送达。
- Apply / Discard 改为等待服务端回执，只有确认提交后才告诉模型“已应用”；补丁在审阅后被改过时拒绝应用。
- 流式解析按 SSE 规范分帧；流中断、输出被截断或参数不完整的工具调用不再执行，而是报错给模型。
- 发给模型的上下文由完整会话记录按需生成，工具调用与结果始终成对；压缩返回空摘要时保留原历史。
- 子任务完成后自动通知主 Agent，不再需要反复轮询。
- 新增核心循环、传输解析、上下文构造和取消信号的回归测试。

## 2026-11-20 Agent 重构：工具目录与执行调度
- 将 21 个工具的协议定义和副作用元数据集中到共享工具目录，LLM 传输层不再内嵌工具 schema。
- 主 Agent 和子 Agent 通过显式工具注册表执行调用，保留各自的处理逻辑和 profile 权限限制。
- 修正批次调度顺序：只并行执行连续的只读调用，写操作、计划更新和交互工具按模型原顺序形成屏障，避免读请求跨越写入读取旧状态。
- 两类 Agent 共用有界工具执行池；取消、异常和队列满均保留逐条调用结果，重复调用不再因 Map 键相同而覆盖结果。
- 增加旧协议快照对照和工具执行回归测试。

## 2026-11-19 Agent 重构：运行边界与会话快照
- 为每轮客户端 Agent 执行引入独立运行身份，在退服、项目切换和会话关闭后拒绝旧流式回调、工具请求与 UI 更新。
- 将运行结束标记放到最后一批客户端更新之后，避免最后回复尚未显示就提前进入空闲状态。
- 会话保存改为客户端线程上的一致快照，并通过单一写入队列按顺序存盘，避免旧会话混入新项目的聊天、计划或选项。
- 关闭会话时停止关联子任务的后续工具派发，并清理断线后的待处理工具请求。
- 增加共享 JUnit 5 回归测试，覆盖两个受支持的 Minecraft 版本。
## 2026-03-21 长期记忆层与多 system 上下文保留
- 在现有会话压缩（compaction）之外，新增独立的客户端持久化记忆层：把稳定的用户偏好与项目事实写入 `config/p2s_memories_v1/`，并在后续会话中作为前置 system prompt 注入（`pi-agent-core` 重构后改为随每轮系统提示词稳定附带）。
- 持久化记忆与会话历史解耦，压缩当前 session history 时不再等同于“忘掉长期记忆”；会话恢复后也会重新装载这层 durable memory。
- 配置界面新增长期记忆开关与全局 / 项目记忆条数上限，便于控制 durable memory 的规模。

## 2026-03-09 Patch 工具语义对齐
- 关闭中间编辑区后不再切到 gameplay input，避免界面保持收起态时无法重新操作。
- 让聊天界面在重新打开时保留左目录 / 中编辑区 / 右会话栏的开启或关闭状态。
- 修复聊天界面中间编辑区关闭按钮与“获取”按钮的重叠点击区域。
- 清理 TOML patch 重构残留：移除 `upsert_part` 兼容路径，并恢复严格的 `insert_part` / `insert_actions` 语义分工。
- 批量修正内置 skills / profiles 的 patch 示例与提示词，要求“新建 part 用 `insert_part`，已有 part 增量修改用 `insert_actions`”。

## 2025-11-30 基础版本落地
- 完成 Fabric 模组初始化：工程骨架、构建/CI、主入口、命令系统、LLM 调用、结构构建与存档能力。
- 配置与 Prompt 管理体系成型：支持多 prompt、active prompt 切换、`/p2sprompt` 管理命令，以及配置持久化。
- 存储格式升级：由原始字符串内容转为结构化 JSON 存档，并兼容旧格式读取。
- 结构动作能力增强：新增 `facing` 方向处理。
- 文档与发布流程补齐：README 扩展为完整使用说明，新增基于 tag 的发布工作流。

## 2026-02-25 ~ 2026-02-26 Agent 原型阶段
- 多次 WIP 快照后，落地 agent tool loop 与结构摘要 UI，形成后续会话式工作流基础。

## 2026-02-27 会话与 Patch 稳定化
- 增加会话配置 UI 与基于物品的选区交互。
- 修复 patch 编排校验与自动应用行为。
- 加强 patch 校验与方块 ID 处理的健壮性。
- 整理并提交阶段性工作区改动。

## 2026-02-28 客户端能力全面增强
- 建立客户端 skill-agent 工作流，并完善镜像构建配置。
- 引入异步 subagent 委派与 profile 化工具控制。
- 将客户端 skills 改为全局共享。
- 默认 skills/profiles 外置化，并补充 subagent 编排指导。
- 新增显式 todo 规划与用户选项审批流（user-choice）。

## 2026-03-02 体验与可靠性强化
- 配置界面整合为单页签式 `P2SConfigScreen`。
- 支持流式输出、并行工具调用、会话持久化，并放宽循环限制策略。
- 增加 DEBUG 开关、带理由的 discard 交互、按 turn 的历史裁剪。
- 持久化空间状态，并在活跃会话中锁定选区，降低误操作风险。

## 2026-03-03 工作流深度增强与名称
- 模组名称升级为 `P2S Workspace`。
- 聊天 UI 新增可编辑 JSON 上下文面板，并支持按行区间注入上下文。
- Patch 安全性增强：由盲写操作改为严格 `old_actions` 校验。
- Subagent 支持 `continue_subagent`，可恢复失败/完成任务继续执行。
- `read_workspace_state` 增加 part 过滤和行区间读取能力。
- 补充 `.gitignore` 调整。
- 动作模型断代重构：由 `fill/frame/set` 全量切换为 `box/plane/line/points`。
- 新增基础几何表达：`box.mode=solid|shell|walls`、`plane.axis=x|y|z` + `plane.mode=solid|outline`。
- Builder / LLM schema / PatchValidator / PatchEngine / Session 统计与摘要全链路同步到新动作协议。
- 旧动作类型在执行与校验阶段均强制报错并给出迁移提示，不再兼容旧脚本。
- 默认 `default-builder` skill 吸收并转换了外部项目的组件化思路：加入 `墙/空心墙/线/线框/实心框架` 等可组合模板，并统一到本项目单文件 `SKILL.md` 格式与新动作协议。
- 默认 skill 体系拆分为“总控 + 专项”：`default-builder` 负责协议与分流，新增 `size-planner`、`style-knowledge`、`interior-furniture` 分别承载尺寸、风格、内饰桌椅规则，并注册到 `SkillStore` 默认模板。
- 新增 `read_subdoc` 工具：支持按 skill 内相对路径读取子文档；`read_skill` 现返回可读 `subdocs` 列表，`search_skill` 也会检索子文档内容。
- 新增默认技能 `component-library`，并移植外部项目的核心组件示例到 `subdocs`（墙体、框架、门窗、屋顶、楼梯、曲线、几何体、散布）且统一为 `box/plane/line/points` 模式。

## 2026-03-04 上下文编辑器 Tab 化 & Script 同步 & Info 浮层
- **上下文编辑器 Tab 化**：左侧 JSON 编辑器由单一文件模式重构为 `State / Script / Diff` 三 Tab，各自独立维护编辑状态（光标、滚动、内容），Tab 切换时自动保存与恢复。
- **Script Tab & 脚本同步**：新增 `Script` Tab，可通过 `Fetch` 按钮从服务端异步拉取当前 `VbsScriptV2` 脚本；脚本 JSON 随会话 start payload 发送至服务端并在服务端反序列化恢复，实现客户端-服务端脚本状态双向同步。
- **网络协议扩展**：`S2CSessionSyncPayload` / `C2SSessionActionPayload` 增加 `currentScriptJson` 字段，payload 最大长度由 8 KB 提升至 64 KB，支持完整脚本传输。
- **会话持久化增强**：`SessionPersistence` 的 `SavedSession` record 新增 `currentScriptJson`，脚本随会话存盘/读盘自动保存与恢复。
- **Info 浮层 (Overlay)**：消息区上方新增 `[i]` 按钮，点击弹出可滚动半透明浮层，集中显示 Action Required / Pending Patch / Structure Summary / Todo / Checkpoints 等信息段，取代之前占据固定空间的内联渲染方式，大幅释放消息区可用高度。
- **长按选区快速附加上下文**：编辑器内鼠标拖选超过 400 ms 自动进入“长按上下文模式”，松手后直接将选区文本作为上下文添加到队列，选中高亮色由蓝色变为绿色以提供视觉反馈。
- **Diff Tab 控件精简**：Diff 相关操作（Refresh / <D / D>）仅在 Diff Tab 内显示，其他 Tab 不再展示无关按钮；移除 `contextFileInput` 文本框与 `normalizeContextFileName` 方法。

## 2026-03-06 项目 / 工作区 API 与多文档模型
- 引入 M1 项目工作区 API：新增 `list_projects`、`create_project`、`open_project`、`rename_project`、`get_project_state` 等接口。
- 会话模型从单文档改为 **multi-document workspace model**，每个项目可维护多份工作区文件与待处理补丁。
- `read_workspace_state` 精简返回体，并默认读取 committed 版本，降低网络与上下文体积。

## 2026-03-07 项目状态解耦、界面重构与 i18n 补齐
- 将项目状态与会话状态彻底解耦，项目切换与会话恢复逻辑更清晰。
- 新增 `zh_cn` / `en_us` 语言文件，UI、提示、反馈文本全面转向 i18n。
- 聊天界面重构并恢复工作区状态，拆出 `screen` / `screen.chat` / `screen.widget` / `store` 等客户端结构。
- 新增项目列表、工作区浏览器、检查点列表等界面，并继续打磨检查点 / 工作区交互。
- 技能与系统提示改为多行编辑器，提升长文本编辑体验。
- 上下文编辑器的选区与注入体验继续优化。

## 2026-03-08 客户端桥接、上下文压缩与工具日志打磨
- Agent 流程迁移到客户端桥接层，恢复 choice UI，并补齐客户端/服务端双端安装检测。
- 引入本地上下文压缩（local client context compaction），并把相关阈值与提示词暴露到配置界面。
- 聊天 UI、工作区浏览器、检查点界面继续打磨，提升恢复、浏览与选择体验。
- 工具日志支持折叠显示，并限制 session sync 文本长度，降低面板噪声。
- 聊天 explorer 与工具日志表现进一步整理，为后续 TOML 工作流收口铺路。

## 2026-03-09 TOML 工作流收口与面板交互定型
- 工作区正文存储正式切换到 TOML，新增 `WorkspaceTomlCodec` / `PatchTomlCodec` 路径并统一 `workspace_toml` / `patch_toml` 协议。
- 默认 prompts、skills 与 patch 指南同步迁移到 TOML 语义，相关默认 skill 示例也随之更新。
- 清理 TOML 工作区编辑链路，减少旧 JSON 管线遗留逻辑。
- 聊天编辑区支持在游戏内折叠停靠，减轻大面板对视野的遮挡。
- 计划跟踪逻辑统一收束到 `update_plan`，替换早期 todo 口径。
- 移除服务端配置残留：删除 `/p2sreload` 与 `p2s.json` 路径，把 patch/超时等运行参数并回 `p2s_client.json`。
